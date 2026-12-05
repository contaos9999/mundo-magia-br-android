"""Lambda entry point for an explicitly provisioned private configuration and durable ledger."""
import os

from ha_service import handle_configured
from smart_home import handle


def lambda_handler(event, _context):
    config = os.getenv("MMB_ALEXA_CONFIG_PATH")
    ledger = os.getenv("MMB_ALEXA_LEDGER_PATH")
    if not config or not ledger:
        return handle(event, None)
    return handle_configured(event, config, ledger)
