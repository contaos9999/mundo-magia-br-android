"""Bounded retry for transient GitHub API gateway errors, not provenance failures."""
import time
import urllib.error


class EvidenceHttpRetry:
    def __init__(self, sleep=time.sleep):
        self._sleep = sleep
        self._remaining = 2

    def open(self, request, req, *, timeout):
        try:
            return request(req, timeout=timeout)
        except urllib.error.HTTPError as error:
            if error.code not in (502, 503, 504) or self._remaining == 0:
                raise
            header = error.headers.get('Retry-After', '') if error.headers is not None else ''
            if header:
                if not header.isascii() or not header.isdecimal() or len(header) > 2:
                    raise
                delay = int(header)
                if delay > 10:
                    raise
            else:
                delay = 2
            self._remaining -= 1
            error.close()
            self._sleep(delay)
            return request(req, timeout=timeout)
