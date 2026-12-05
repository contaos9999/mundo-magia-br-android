#!/usr/bin/env python3
"""Rebuild the published voice pilot with eSpeak NG, FFmpeg and local FLEURS fixtures."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

from evaluate_embedded_voice import checked_file, digest, require


def convert(row, root, fleurs, espeak, ffmpeg):
    destination = root / row['wav']
    synthetic = None
    if 'source_sha256' in row:
        require(fleurs is not None, 'FLEURS fixtures directory required')
        original = destination.name.removeprefix('fleurs-')
        source = checked_file(fleurs, original, row['source_sha256'])
        inputs = ['-i', str(source)]
    elif row['category'] == 'silence':
        inputs = ['-f', 'lavfi', '-i', 'anullsrc=r=16000:cl=mono', '-t', '2']
    else:
        synthetic = root / 'synthetic.wav'
        speed, pitch, gain = row.get('voice_parameters', (145, 50, 75))
        subprocess.run([espeak, '-v', 'pt-br', '-s', str(speed), '-p', str(pitch), '-a', str(gain),
                        '--stdin', '-w', str(synthetic)], input=row['transcription'].encode('utf-8'),
                       check=True, timeout=30)
        inputs = ['-i', str(synthetic)]
    filters = ['-af', row['filter']] if 'filter' in row else []
    subprocess.run([ffmpeg, '-nostdin', '-v', 'error', '-y', *inputs, *filters, '-vn',
                    '-map_metadata', '-1', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le',
                    str(destination)], check=True, timeout=30)
    require(digest(destination) == row['sha256'], f'PCM differs from recorded fixture: {destination.name}')
    if synthetic is not None:
        synthetic.unlink()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('manifest', type=Path)
    parser.add_argument('destination', type=Path)
    parser.add_argument('--fleurs-dir', type=Path)
    parser.add_argument('--espeak', default='espeak-ng')
    parser.add_argument('--ffmpeg', default='ffmpeg')
    args = parser.parse_args()
    require(not args.destination.exists(), 'Output directory already exists')
    manifest = json.loads(args.manifest.read_text(encoding='utf-8'))
    with tempfile.TemporaryDirectory(dir=args.destination.parent) as staging:
        root = Path(staging) / 'corpus'
        root.mkdir()
        for row in manifest['cases']:
            filename = row['wav']
            require(Path(filename).name == filename and filename.endswith('.wav') and filename != 'synthetic.wav',
                    'Invalid PCM filename')
            convert(row, root, args.fleurs_dir, args.espeak, args.ffmpeg)
        shutil.copyfile(args.manifest, root / 'manifest.json')
        require(not args.destination.exists(), 'Output directory already exists')
        root.rename(args.destination)


if __name__ == '__main__':
    main()
