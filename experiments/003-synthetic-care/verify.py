"""Run the fixture suite offline and check Python output before displaying it."""

from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
import sys
import unittest

from identities import IdentityError, load_pool


def main():
    attempts = 0

    def deny_socket(event, args):
        nonlocal attempts
        if event.startswith("socket."):
            attempts += 1
            raise RuntimeError("offline suite")

    sys.addaudithook(deny_socket)
    try:
        pool = load_pool()
    except IdentityError as error:
        raise SystemExit(str(error)) from None

    output = StringIO()
    with redirect_stdout(output), redirect_stderr(output):
        suite = unittest.defaultTestLoader.discover(str(Path(__file__).parent))
        result = unittest.TextTestRunner(stream=output, verbosity=2).run(suite)

    report = output.getvalue()
    if any(n in report or n[2:] in report for n in pool):
        raise SystemExit("blocked: test number in output")
    if attempts:
        raise SystemExit("blocked: socket activity")
    if not result.wasSuccessful() or result.skipped or not result.testsRun:
        print(report, file=sys.stderr)
        raise SystemExit("incomplete suite")
    print(f"PASS tests={result.testsRun} unique={len(pool)} socket_events=0 output_matches=0")


if __name__ == "__main__":
    main()
