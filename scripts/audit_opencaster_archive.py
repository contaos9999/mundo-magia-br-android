#!/usr/bin/env python3
"""Private full-entry inventory using authenticated prior decoding, without extraction.

ZIP identity and manifest are rechecked. Entry sizes and CRCs are central-directory
metadata, not freshly computed CRCs. Prior decode status is not an Android PASS or
proof of authorization. No media, codec metadata or license is invented.
"""
import argparse
from collections import Counter
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import stat
import zipfile

from reconcile_opencaster_inventory import (
    PIN, MAX_ENTRIES, canonical_names, normalized, parse_manifest, read_bounded,
    reconcile_prior, require, route, safe_name, sha, valid_hash,
)

MAX_ARCHIVE = 640 * 1024 * 1024
MAX_MEMBER = 256 * 1024 * 1024
MAX_EXPANDED = 2 * 1024 * 1024 * 1024
EXECUTABLE = {'.exe', '.dll', '.so', '.dylib', '.apk', '.dex', '.jar', '.class', '.bat', '.cmd',
              '.ps1', '.sh', '.py', '.js', '.msi', '.com', '.scr', '.vbs', '.elf', '.appimage'}


def regular(path):
    path = Path(path)
    require(path.is_file() and not path.is_symlink(), 'Expected local regular file')
    return path


def digest(path):
    with regular(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def entries_of(archive):
    entries = archive.infolist()
    require(1 <= len(entries) <= MAX_ENTRIES, 'ZIP entry count outside limits')
    names, folded, files = set(), set(), set()
    expanded = 0
    for entry in entries:
        name = entry.filename.rstrip('/') if entry.is_dir() else entry.filename
        require(entry.orig_filename == entry.filename and safe_name(name) and name.lower() not in folded,
                'Unsafe or duplicate ZIP path')
        folded.add(name.lower()); names.add(name)
        mode = entry.external_attr >> 16
        kind = stat.S_IFMT(mode)
        require(kind in (0, stat.S_IFDIR if entry.is_dir() else stat.S_IFREG), 'Non-regular ZIP entry')
        require(not (entry.flag_bits & 1) and entry.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED),
                'Encrypted or unsupported ZIP entry')
        require(0 <= entry.file_size <= MAX_MEMBER, 'ZIP entry size outside limits')
        expanded += entry.file_size
        require(expanded <= MAX_EXPANDED, 'Expanded ZIP exceeds limit')
        if entry.is_dir():
            require(entry.file_size == 0, 'Directory contains data')
        else:
            require(PurePosixPath(name).suffix.lower() not in EXECUTABLE and not mode & 0o111,
                    'Executable ZIP entry rejected')
            files.add(name.lower())
    for name in names:
        require(not any(str(parent).lower() in files for parent in PurePosixPath(name).parents if str(parent) != '.'),
                'File used as parent directory')
    return entries


def audit(archive, archive_sha, prior, prior_sha, decode_log, names, manifest_pin=PIN):
    require(valid_hash(archive_sha) and valid_hash(prior_sha), 'Independent prior hashes required')
    archive = regular(archive)
    require(0 < archive.stat().st_size <= MAX_ARCHIVE, 'ZIP size outside limits')
    # Use the same open descriptor for identity and central directory inspection.
    with archive.open('rb') as source:
        before = os.fstat(source.fileno())
        require(hashlib.file_digest(source, 'sha256').hexdigest() == archive_sha, 'ZIP digest differs')
        source.seek(0)
        with zipfile.ZipFile(source) as package:
            entries = entries_of(package)
            info = package.getinfo('SHA256SUMS.txt')
            require(not info.is_dir() and 0 < info.file_size <= 1024 * 1024, 'Invalid manifest entry')
            with package.open(info) as manifest:
                raw = manifest.read(1024 * 1024 + 1)
            sums = parse_manifest(raw, manifest_pin)
            require(set(sums) == {i.filename for i in entries if not i.is_dir() and i.filename != info.filename},
                    'ZIP and manifest inventories differ')
            previous = reconcile_prior(prior, prior_sha, archive_sha, manifest_pin, sums)
            require(digest(decode_log) == previous['decode_log_sha256'], 'Prior decode log digest differs')
            status = {row['member']: row['decode'] for row in json.loads(prior)['files']}
            counts = Counter(sums.values())
            rows = []
            for entry in entries:
                member = entry.filename
                kind, subject = ('directory', '') if entry.is_dir() else ('manifest', '') if member == info.filename else route(member)
                matches = [ident for ident, aliases in names.items() if normalized(subject) in aliases] if kind in ('spell_sound', 'spell_video') else []
                digest_value = sums.get(member, manifest_pin if kind == 'manifest' else None)
                prior_status = status.get(member, 'NOT_APPLICABLE')
                if kind in ('directory', 'manifest', 'non_media'):
                    decision = 'STRUCTURAL_OR_NON_MEDIA_REVIEW'
                elif prior_status != 'PASS':
                    decision = 'PENDING_DECODE' if prior_status == 'NOT_RUN' else 'DECODE_FAILED'
                elif kind == 'unrouted_media':
                    decision = 'PENDING_FORMAT_OR_ROUTE'
                elif kind in ('spell_sound', 'spell_video') and len(matches) != 1:
                    decision = 'SUPPLEMENTAL_NO_UNIQUE_CANONICAL_ID'
                else:
                    decision = 'PENDING_ANDROID_AND_AUTHORIZATION'
                rows.append({'member': member, 'category': kind, 'subject': subject,
                    'canonical_id': matches[0] if len(matches) == 1 else None,
                    'bytes': entry.file_size, 'compressed_bytes': entry.compress_size,
                    'crc32_declared': f'{entry.CRC:08x}', 'sha256_expected': digest_value,
                    'duplicate_content': digest_value in counts and counts[digest_value] > 1,
                    'prior_decode': prior_status, 'decision': decision,
                    'duration_ms': None, 'width': None, 'height': None, 'codec': None,
                    'android_material_pass': False, 'authorization_verified': False})
        after = os.fstat(source.fileno())
        require((before.st_size, before.st_mtime_ns, before.st_ctime_ns) == (after.st_size, after.st_mtime_ns, after.st_ctime_ns),
                'ZIP changed during audit')
    return {'schema': 1, 'archive_sha256': archive_sha, 'archive_bytes': before.st_size,
            'manifest_sha256': manifest_pin, 'prior_report_sha256': prior_sha,
            'decode_log_sha256': previous['decode_log_sha256'], 'entries': len(rows),
            'manifest_files': len(sums), 'categories': dict(sorted(Counter(r['category'] for r in rows).items())),
            'decisions': dict(sorted(Counter(r['decision'] for r in rows).items())),
            'prior_decode': previous['reported_decode'], 'new_decodes': 0, 'new_extractions': 0,
            'crc_scope': 'CENTRAL_DIRECTORY_ONLY', 'metadata_scope': 'PENDING_ORIGINAL_PROBE_REPORT',
            'android_material_pass': False, 'authorization_verified': False, 'files': rows}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for key in ('archive', 'prior-report', 'decode-log', 'canonical', 'out'):
        p.add_argument('--'+key, type=Path, required=True)
    for key in ('archive-sha256', 'prior-report-sha256'):
        p.add_argument('--'+key, required=True)
    args = p.parse_args()
    require(os.environ.get('GITHUB_ACTIONS') != 'true', 'Local private audit only')
    result = audit(args.archive, args.archive_sha256, read_bounded(regular(args.prior_report), 8 * 1024 * 1024),
                   args.prior_report_sha256, args.decode_log, canonical_names(args.canonical))
    fd = os.open(args.out, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(fd, 'w', encoding='utf-8') as output:
        json.dump(result, output, ensure_ascii=False, sort_keys=True)
    print(json.dumps({k: v for k, v in result.items() if k != 'files'}, sort_keys=True))


if __name__ == '__main__':
    main()
