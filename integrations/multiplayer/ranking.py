"""Optional private league. Only the authoritative room engine writes results."""
import argparse
import hmac
import json
import os
import re
import sqlite3
from contextlib import closing
from pathlib import Path


class LeagueRejected(Exception):
    pass


class League:
    def __init__(self, directory):
        self.directory = Path(directory).resolve(strict=True)
        if not self.directory.is_dir() or self.directory.stat().st_mode & 0o077:
            raise LeagueRejected("League directory must be private")
        self.enrollment = self.directory / "players.json"
        self.database = self.directory / "ranking.sqlite"
        self.players()
        with closing(self.connect()) as db, db:
            db.execute("""CREATE TABLE IF NOT EXISTS matches (
                room TEXT PRIMARY KEY NOT NULL,
                host TEXT,
                guest TEXT CHECK (host != guest),
                outcome TEXT NOT NULL CHECK(outcome IN ('FIRST_WINS', 'SECOND_WINS', 'DRAW'))
            )""")

    def connect(self):
        descriptor = os.open(self.database, os.O_CREAT | os.O_RDWR | os.O_NOFOLLOW, 0o600)
        try:
            if os.fstat(descriptor).st_mode & 0o077:
                raise LeagueRejected("Ranking database must be private")
        finally:
            os.close(descriptor)
        return sqlite3.connect(self.database, timeout=3)

    def players(self):
        if self.enrollment.is_symlink() or self.enrollment.stat().st_mode & 0o077:
            raise LeagueRejected("League membership file must be private")
        with self.enrollment.open(encoding="utf-8") as stream:
            raw = stream.read(64 * 1024 + 1)
        if len(raw) > 64 * 1024:
            raise LeagueRejected("League membership file is too large")
        players = json.loads(raw)
        if not isinstance(players, dict) or len(players) > 500:
            raise LeagueRejected("Invalid membership")
        for member, fingerprint in players.items():
            if (not re.fullmatch(r"[a-z0-9_]{1,32}", member)
                    or not isinstance(fingerprint, str) or not re.fullmatch(r"[0-9a-f]{64}", fingerprint)):
                raise LeagueRejected("Invalid membership")
        if len(set(players.values())) != len(players):
            raise LeagueRejected("Membership credentials must be distinct")
        return players

    def authenticate(self, credential_digest):
        match = next((member for member, fingerprint in self.players().items()
                      if hmac.compare_digest(credential_digest, bytes.fromhex(fingerprint))), None)
        if match is None:
            raise LeagueRejected("Membership denied")
        return match, credential_digest.hex()

    def validate(self, *members):
        players = self.players()
        for member, authorized_fingerprint in members:
            live_fingerprint = players.get(member, "")
            if not hmac.compare_digest(live_fingerprint, authorized_fingerprint):
                raise LeagueRejected("Membership revoked")

    def record(self, room, host, guest, outcome):
        self.validate(host, guest)
        with closing(self.connect()) as db, db:
            db.execute("INSERT INTO matches VALUES (?, ?, ?, ?)", (room, host[0], guest[0], outcome))

    def erase_revoked_member(self, member):
        if not re.fullmatch(r"[a-z0-9_]{1,32}", member) or member in self.players():
            raise LeagueRejected("Revoke the member before erasing its results")
        with closing(self.connect()) as db, db:
            db.execute("PRAGMA secure_delete = ON")
            db.execute("UPDATE matches SET host = NULL WHERE host = ?", (member,))
            db.execute("UPDATE matches SET guest = NULL WHERE guest = ?", (member,))
            db.execute("DELETE FROM matches WHERE host IS NULL AND guest IS NULL")

    def standing(self, credential_digest):
        member, fingerprint = self.authenticate(credential_digest)
        active = self.players()
        if not hmac.compare_digest(active.get(member, ""), fingerprint):
            raise LeagueRejected("Membership denied")
        with closing(self.connect()) as db:
            rows = db.execute("""
                WITH results(member, points) AS (
                    SELECT host, CASE outcome WHEN 'FIRST_WINS' THEN 3 WHEN 'DRAW' THEN 1 ELSE 0 END FROM matches
                    UNION ALL
                    SELECT guest, CASE outcome WHEN 'SECOND_WINS' THEN 3 WHEN 'DRAW' THEN 1 ELSE 0 END FROM matches
                )
                SELECT member, COUNT(*), SUM(points) FROM results WHERE member IS NOT NULL GROUP BY member
            """).fetchall()
        standings = {row[0]: (row[1], row[2]) for row in rows if row[0] in active}
        played, points = standings.get(member, (0, 0))
        position = None if played == 0 else 1 + sum(value[1] > points for value in standings.values())
        return {"played": played, "points": points, "position": position}


def main():
    parser = argparse.ArgumentParser(description="Erase the identity of a revoked member from the private league")
    parser.add_argument("--league-directory", required=True)
    parser.add_argument("--erase-revoked", required=True)
    args = parser.parse_args()
    League(args.league_directory).erase_revoked_member(args.erase_revoked)


if __name__ == "__main__":
    main()
