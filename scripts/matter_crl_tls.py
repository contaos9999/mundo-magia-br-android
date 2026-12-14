"""TLS policy for the bounded Matter CRL HTTPS transport."""
import ssl


def crl_tls_context():
    context = ssl.create_default_context()
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    return context
