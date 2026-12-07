#!/usr/bin/env python3
"""Summarize all expected targets; absent/empty/skipped results never count as a pass."""
import argparse
import json
import re
from pathlib import Path


def summarize(root):
    versions = [line.split('#')[0].strip() for line in (root / 'versions.txt').read_text().splitlines()]
    rows = []
    for server in ('spigot', 'paper'):
        for version in filter(None, versions):
            directory = ('paper-' if server == 'paper' else '') + version
            results = root / 'build/spigot-testing' / directory / 'results'
            summary = results / 'summary.properties'
            row = dict(server=server, version=version, status='NO RESULTS', passed=0, failed=0, skipped=0,
                       server_build=None)
            if summary.exists():
                values = dict(line.split('=', 1) for line in summary.read_text().splitlines()
                              if '=' in line and not line.startswith('#'))
                row.update(passed=int(values.get('succeeded', 0)), failed=int(values.get('failed', 0)),
                           skipped=int(values.get('skipped', 0)) + int(values.get('aborted', 0)))
                found = int(values.get('found', 0))
                row['server_build'] = values.get('server', '').replace('\\:', ':')
                row['status'] = 'PASS' if found > 0 and row['passed'] == found and not row['failed'] and not row['skipped'] else 'FAIL'
            log = results / 'server.log'
            if log.exists():
                text = log.read_text(errors='replace')
                if 'Error occurred while enabling BetterRTP ' in text or re.search(r'Could not load.*BetterRTP', text):
                    row['status'] = 'STARTUP FAILURE'
                elif re.search(r'\bat (?:\S*/)?me\.SuperRonanCraft\.BetterRTP\.|'
                               r'Could not pass event .* to BetterRTP|'
                               r'Task #.* for BetterRTP .* generated an exception', text):
                    row['status'] = 'RUNTIME ERROR'
            row['results'] = str(results.relative_to(root))
            rows.append(row)
    return rows


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--json', action='store_true')
    parser.add_argument('--server', choices=('spigot', 'paper'))
    parser.add_argument('--version')
    args = parser.parse_args()
    rows = summarize(Path(__file__).resolve().parent)
    rows = [row for row in rows if (not args.server or row['server'] == args.server)
            and (not args.version or row['version'] == args.version)]
    if not rows:
        parser.error('No configured target matches these filters')
    if args.json:
        print(json.dumps(rows, indent=2))
    else:
        print('| Server | Minecraft | Result | Passed | Failed | Skipped/aborted |')
        print('|---|---|---|---:|---:|---:|')
        for row in rows:
            print('| {server} | {version} | {status} | {passed} | {failed} | {skipped} |'.format(**row))
    raise SystemExit(0 if all(row['status'] == 'PASS' for row in rows) else 1)
