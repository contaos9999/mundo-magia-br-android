#!/usr/bin/env python3
"""Bounded Maven rate-limit recovery; never bypass artifact verification."""
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
import math
import sys

DEFAULT_WAIT = 60
MIN_WAIT = 30
MAX_WAIT = 180


def retry_delay(value: str | None, now: datetime | None = None) -> int | None:
    """Return a conservative delay; None means the server requests too long a wait."""
    seconds = DEFAULT_WAIT
    if value:
        try:
            seconds = int(value.strip())
        except ValueError:
            try:
                deadline = parsedate_to_datetime(value)
                if deadline.tzinfo is None:
                    deadline = deadline.replace(tzinfo=timezone.utc)
                seconds = math.ceil((deadline - (now or datetime.now(timezone.utc))).total_seconds())
            except (ValueError, TypeError, OverflowError):
                seconds = DEFAULT_WAIT
    if seconds > MAX_WAIT:
        return None
    return max(MIN_WAIT, seconds)


if __name__ == "__main__":
    delay = retry_delay(sys.argv[1] if len(sys.argv) > 1 else None)
    if delay is None:
        sys.exit("Retry-After exceeds the bounded recovery budget; no retry.")
    print(delay)
