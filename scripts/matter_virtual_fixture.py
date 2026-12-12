#!/usr/bin/env python3
"""Create an isolated Matter software-light identity; never use production roots or credentials."""
import argparse
import datetime as dt
import hashlib
import json
import os
import subprocess
from pathlib import Path
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

VID = 0xFFF1
PID = 0x8000
VID_OID = x509.ObjectIdentifier('1.3.6.1.4.1.37244.2.1')
PID_OID = x509.ObjectIdentifier('1.3.6.1.4.1.37244.2.2')


def subject(label, vid=None, pid=None):
    attributes = [x509.NameAttribute(x509.NameOID.COMMON_NAME, label)]
    if vid is not None:
        attributes.append(x509.NameAttribute(VID_OID, f'{vid:04X}'))
    if pid is not None:
        attributes.append(x509.NameAttribute(PID_OID, f'{pid:04X}'))
    return x509.Name(attributes)


def certificate(name, key, issuer, issuer_key, now, path_length=None):
    ca = path_length is not None
    return (x509.CertificateBuilder().subject_name(name).issuer_name(issuer).public_key(key.public_key())
            .serial_number(x509.random_serial_number()).not_valid_before(now-dt.timedelta(days=1))
            .not_valid_after(now+dt.timedelta(days=2)).add_extension(x509.BasicConstraints(ca, path_length), True)
            .add_extension(x509.KeyUsage(not ca, False, False, False, False, ca, ca, False, False), True)
            .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()), False)
            .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(issuer_key.public_key()), False)
            .sign(issuer_key, hashes.SHA256()))


def der(cert):
    return cert.public_bytes(serialization.Encoding.DER)


def crl(cert, key, now):
    return (x509.CertificateRevocationListBuilder().issuer_name(cert.subject)
            .last_update(now-dt.timedelta(minutes=1)).next_update(now+dt.timedelta(hours=3))
            .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(key.public_key()), False)
            .add_extension(x509.CRLNumber(1), False).sign(key, hashes.SHA256())
            .public_bytes(serialization.Encoding.DER))


def prepare(output, now=None):
    now = now or dt.datetime.now(dt.timezone.utc)
    output.mkdir(mode=0o700, parents=True, exist_ok=False)
    public = output/'android-test-assets'/'matter-virtual-lab'
    public.mkdir(mode=0o700, parents=True)
    keys = [ec.generate_private_key(ec.SECP256R1()) for _ in range(3)]
    root_key, pai_key, dac_key = keys
    root_name = subject('MMB isolated lab PAA')
    root = certificate(root_name, root_key, root_name, root_key, now, 1)
    pai = certificate(subject('MMB isolated lab PAI', VID), pai_key, root.subject, root_key, now, 0)
    dac = certificate(subject('MMB isolated lab light', VID, PID), dac_key, pai.subject, pai_key, now)
    for name, data in {'paa.der':der(root),'pai.der':der(pai),'dac.der':der(dac),
                       'paa.crl':crl(root,root_key,now),'pai.crl':crl(pai,pai_key,now)}.items():
        (public/name).write_bytes(data)
    provider = {'dac_cert':der(dac).hex(),'pai_cert':der(pai).hex(),
                'dac_private_key':dac_key.private_numbers().private_value.to_bytes(32,'big').hex(),
                'dac_public_key':dac_key.public_key().public_bytes(serialization.Encoding.X962,
                                                                   serialization.PublicFormat.UncompressedPoint).hex(),
                'basic_info_pid':PID,'is_success_case':'true','description':'isolated virtual lab'}
    return public, provider


def git_blob_id(raw):
    # Bind both public upstream test credentials to the pinned Git objects.
    return hashlib.sha1(f'blob {len(raw)}\0'.encode() + raw).hexdigest()


def development_signer(chip_cert):
    directory = chip_cert.parent/'lab-cd-signing'
    cert, key = directory/'cert.pem', directory/'key.pem'
    for path, expected in ((cert,'0392cd2b6a5dd6a98b9d06e35fe5a9f07ea761fb'),
                           (key,'fcf844d3ee0920a872ebea319c276f33e6b5fd5d')):
        if git_blob_id(path.read_bytes()) != expected:
            raise ValueError('unexpected upstream development CD signer')
    return cert, key


def generate(output, chip_cert):
    cert, key = development_signer(chip_cert)
    public, provider = prepare(output)
    cd_path = output/'cd.der'
    subprocess.run([str(chip_cert),'gen-cd','--key',str(key),'--cert',str(cert),
                    '--out',str(cd_path),'--format-version','1','--vendor-id','FFF1','--product-id','8000',
                    '--device-type-id','0101','--certificate-id','CSA00000SWC00000-00','--security-level','0',
                    '--security-info','0','--version-number','1','--certification-type','0',
                    '--authorized-paa-cert',str(public/'paa.der')], check=True, timeout=30)
    raw = cd_path.read_bytes()
    if not 1 <= len(raw) <= 8192 or raw[0] != 0x30:
        raise ValueError('invalid signed CD envelope')
    (public/'cd.der').write_bytes(raw)
    (public/'cd-signer.der').write_bytes(der(x509.load_pem_x509_certificate(cert.read_bytes())))
    provider['certification_declaration'] = raw.hex()
    target = output/'dac-provider.json'
    target.write_text(json.dumps(provider,separators=(',',':'))+'\n')
    target.chmod(0o600)
    print('Generated isolated virtual-light credentials and public Android test assets.')


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output',type=Path)
    parser.add_argument('chip_cert',type=Path)
    args=parser.parse_args()
    os.umask(0o077)
    generate(args.output,args.chip_cert.resolve(strict=True))
