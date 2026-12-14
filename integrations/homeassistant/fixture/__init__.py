"""Test-only bootstrap for a fresh, isolated Home Assistant container."""
import os
from datetime import timedelta

from homeassistant.auth.const import GROUP_ID_USER


def write_private(path, token):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "w", encoding="ascii") as stream:
        stream.write(token)


async def async_setup(hass, _config):
    user = await hass.auth.async_create_user("Mundo Magia CI", group_ids=[GROUP_ID_USER], local_only=True)
    refresh = await hass.auth.async_create_refresh_token(
        user,
        "https://127.0.0.1:8444/",
        access_token_expiration=timedelta(minutes=20),
    )
    token = hass.auth.async_create_access_token(refresh)
    await hass.async_add_executor_job(write_private, hass.config.path("mmb_fixture_token"), token)
    return True
