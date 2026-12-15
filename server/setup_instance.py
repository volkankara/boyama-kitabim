"""Install checked model weights and pair Android with this server's public CA."""
import argparse
import base64
from datetime import datetime, timedelta, timezone
import hashlib
import ipaddress
from pathlib import Path
import secrets
import ssl
from urllib.request import urlopen

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

from serve import PORT, current_lan


WEIGHTS = {
    "contour.onnx": (
        "https://huggingface.co/ipsilondev/informative-drawings-onnx/resolve/8b82fc0163faed5e4e2c002c51cfa9cdaddee1cc/contour_fp32.onnx",
        "ad2afcd1c5df459e2ff8e23dee888fc68b8b7b22dd3752f9e36f94acd19622a4"),
    "person.onnx": (
        "https://huggingface.co/opencv/human_segmentation_pphumanseg/resolve/e876e63603f6c65c1a22576bfd5fc7c07ecf9eb9/human_segmentation_pphumanseg_2023mar.onnx",
        "552d8a984054e59b5d773d24b9b12022b22046ceb2bbc4c9aaeaceb36a9ddf24"),
    "face.onnx": (
        "https://huggingface.co/opencv/face_detection_yunet/resolve/3cc26e7f1014a5ee5d74a42acee58bafc9d0a310/face_detection_yunet_2023mar.onnx",
        "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4"),
}


def sha256(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def install_models(directory):
    directory.mkdir(parents=True, exist_ok=True)
    for name, (url, expected) in WEIGHTS.items():
        target = directory / name
        if target.is_file() and sha256(target) == expected:
            continue
        temp = target.with_suffix(".download")
        try:
            with urlopen(url, timeout=60) as source, temp.open("wb") as output:
                while chunk := source.read(256 * 1024):
                    output.write(chunk)
            if sha256(temp) != expected:
                raise ValueError(f"Model checksum mismatch: {name}")
            temp.replace(target)
        finally:
            temp.unlink(missing_ok=True)


def write_atomic(path, data):
    temp = path.with_suffix(".new")
    temp.write_bytes(data)
    temp.replace(path)


def key_bytes(key):
    return key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                             serialization.NoEncryption())


def certificate(name, issuer_name, public_key, days):
    now = datetime.now(timezone.utc)
    return (x509.CertificateBuilder().subject_name(name).issuer_name(issuer_name).public_key(public_key)
            .serial_number(x509.random_serial_number()).not_valid_before(now - timedelta(days=1))
            .not_valid_after(now + timedelta(days=days)))


def identity(directory, public=None):
    directory.mkdir(parents=True, exist_ok=True)
    ca_file, key_file = directory / "ca.pem", directory / "ca-key.pem"
    if ca_file.exists():
        ca = x509.load_pem_x509_certificate(ca_file.read_bytes())
        key = serialization.load_pem_private_key(key_file.read_bytes(), None)
    else:
        key = (serialization.load_pem_private_key(key_file.read_bytes(), None) if key_file.exists()
               else ec.generate_private_key(ec.SECP256R1()))
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Boyama Kitabim Private CA")])
        ca = (certificate(name, name, key.public_key(), 3650)
              .add_extension(x509.BasicConstraints(ca=True, path_length=0), critical=True)
              .add_extension(x509.KeyUsage(False, False, False, False, False, True, True, None, None), critical=True)
              .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()), False)
              .sign(key, hashes.SHA256()))
        write_atomic(key_file, key_bytes(key))
        write_atomic(ca_file, ca.public_bytes(serialization.Encoding.PEM))
    host = public or "boyama-" + ca.fingerprint(hashes.SHA256()).hex()[:10] + ".local"
    address = x509.IPAddress(ipaddress.ip_address(public)) if public else x509.DNSName(host)
    leaf = directory / "server.pem"
    leaf_key = directory / "server-key.pem"
    if (not leaf.is_file() or not leaf_key.is_file() or
            x509.load_pem_x509_certificate(leaf.read_bytes()).not_valid_after_utc < datetime.now(timezone.utc) + timedelta(days=30)):
        service_key = ec.generate_private_key(ec.SECP256R1())
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, host)])
        # Apple devices reject a server certificate valid for more than 825 days, counting the day before today.
        signed = (certificate(name, ca.subject, service_key.public_key(), 824)
                  .add_extension(x509.BasicConstraints(ca=False, path_length=None), True)
                  .add_extension(x509.SubjectAlternativeName([address, x509.IPAddress(ipaddress.ip_address("127.0.0.1"))]), False)
                  .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]), False)
                  .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(key.public_key()), False)
                  .sign(key, hashes.SHA256()))
        write_atomic(leaf_key, key_bytes(service_key))
        write_atomic(leaf, signed.public_bytes(serialization.Encoding.PEM))
    check = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    check.load_cert_chain(leaf, leaf_key)
    write_atomic(directory / "hostname", host.encode())
    return host, base64.b64encode(ca.public_bytes(serialization.Encoding.DER)).decode("ascii")


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--home", type=Path, required=True)
    args.add_argument("--connection", type=Path, required=True)
    args.add_argument("--public-ip", help="Pair the apps with this internet address instead of the local network.")
    options = args.parse_args()
    install_models(options.home / "models")
    host, ca = identity(options.home / "identity", options.public_ip)
    if options.public_ip:
        token = options.home / "identity/token"
        if not token.is_file():
            write_atomic(token, secrets.token_urlsafe(32).encode())
        settings = f"endpoint=https://{host}:{PORT}/v1/convert\npublicCa={ca}\ntoken={token.read_text()}\n"
    else:
        lan = current_lan()
        if not lan:
            raise RuntimeError("Yerel ağ adresi bulunamadı. Wi-Fi veya Ethernet bağlantısını kontrol edin.")
        settings = f"endpoint=https://{host}:{PORT}/v1/convert\nfallbackIp={lan.ip}\npublicCa={ca}\n"
    write_atomic(options.connection, settings.encode("ascii"))
    print(f"HTTPS endpoint: https://{host}:{PORT}/v1/convert")


if __name__ == "__main__":
    main()
