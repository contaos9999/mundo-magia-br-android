import io
import unittest
import urllib.error
from email.message import Message
from unittest.mock import Mock
from evidence_http_retry import EvidenceHttpRetry


def http_error(status, retry_after=None):
    headers = Message()
    if retry_after is not None:
        headers['Retry-After'] = retry_after
    return urllib.error.HTTPError('https://api.github.com/fixture', status, 'fixture', headers, io.BytesIO())


class EvidenceHttpRetryTests(unittest.TestCase):
    def test_one_transient_retry_preserves_request(self):
        req, response = object(), object()
        request = Mock(side_effect=[http_error(502), response])
        sleep = Mock()
        retry = EvidenceHttpRetry(sleep=sleep)
        self.assertIs(response, retry.open(request, req, timeout=60))
        self.assertEqual(2, request.call_count)
        self.assertEqual(request.call_args_list[0], request.call_args_list[1])
        sleep.assert_called_once_with(2)

    def test_nontransient_redirect_and_rate_limit_not_retried(self):
        for status in (302, 400, 401, 403, 404, 429, 500):
            with self.subTest(status=status):
                request = Mock(side_effect=http_error(status))
                sleep = Mock()
                with self.assertRaises(urllib.error.HTTPError):
                    EvidenceHttpRetry(sleep=sleep).open(request, object(), timeout=60)
                request.assert_called_once()
                sleep.assert_not_called()

    def test_per_request_and_global_budget(self):
        retry = EvidenceHttpRetry(sleep=Mock())
        request = Mock(side_effect=[http_error(502), http_error(503)])
        with self.assertRaises(urllib.error.HTTPError):
            retry.open(request, object(), timeout=60)
        self.assertEqual(2, request.call_count)
        request = Mock(side_effect=[http_error(504, '4'), 'ok'])
        self.assertEqual('ok', retry.open(request, object(), timeout=60))
        request = Mock(side_effect=http_error(502))
        with self.assertRaises(urllib.error.HTTPError):
            retry.open(request, object(), timeout=60)
        request.assert_called_once()

    def test_excessive_or_ambiguous_retry_after_denied(self):
        for header in ('11', 'tomorrow', '-1'):
            with self.subTest(header=header):
                request = Mock(side_effect=http_error(503, header))
                sleep = Mock()
                with self.assertRaises(urllib.error.HTTPError):
                    EvidenceHttpRetry(sleep=sleep).open(request, object(), timeout=60)
                request.assert_called_once()
                sleep.assert_not_called()

if __name__ == '__main__':
    unittest.main()
