#!/usr/bin/env python3
"""Provision official Folia builds and run Plugwright against one identical release JAR."""
import argparse
import datetime
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import urllib.request
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parent.parent
API = 'https://fill.papermc.io/v3/projects/folia'
UA = 'BetterRTP-compatibility-tests/1.0 (https://github.com/SuperRonanCraft/BetterRTP)'
EXPECTED_TESTS = 8
VIA_VERSION = '3.4.14'
VIA_SHA256 = '2894bbfb2f4342f8fde887af6c689313efd5b0e46a8006775eea0e21e2948ab5'


def versions():
    return [v for line in (ROOT / 'versions.txt').read_text().splitlines()
            if (v := line.split('#')[0].strip())]


def fetch(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': UA}), timeout=120) as r:
        return r.read()


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def java_for(major):
    candidates = []
    for key in (f'JAVA{major}_HOME', f'JAVA_HOME_{major}_X64', 'JAVA_HOME'):
        if os.environ.get(key):
            candidates.append(Path(os.environ[key]) / 'bin/java')
    if shutil.which('java'):
        candidates.append(Path(shutil.which('java')))
    candidates.extend((Path.home() / '.gradle/jdks').glob('*/bin/java'))
    for java in candidates:
        p = subprocess.run([str(java), '-version'], capture_output=True, text=True)
        if re.search(r'version "' + str(major) + r'[.\"]', p.stderr + p.stdout):
            return str(java)
    raise RuntimeError(f'Java {major} required; set JAVA{major}_HOME')


def free_port():
    with socket.socket() as s:
        s.bind(('127.0.0.1', 0))
        return s.getsockname()[1]


def latest_server(version):
    builds = json.loads(fetch(f'{API}/versions/{version}/builds'))
    available = [b for b in builds if 'server:default' in b.get('downloads', {})]
    if not available:
        raise RuntimeError(f'No downloadable official Folia build for {version}')
    build = max(available, key=lambda b: b['id'])
    download = build['downloads']['server:default']
    return {'version': version, 'build': build['id'], 'channel': build.get('channel'),
            'sha256': download['checksums']['sha256'], 'url': download['url']}


def cached_download(cache, name, url, checksum):
    if not re.fullmatch(r'[0-9a-f]{64}', checksum):
        raise RuntimeError(f'Invalid SHA-256 for {name}')
    cached = cache / name
    if cached.is_file() and digest(cached) == checksum:
        return cached
    # A partial/invalid download must not become a reusable cache entry.
    fd, partial_name = tempfile.mkstemp(prefix=name + '.', suffix='.part', dir=cache)
    os.close(fd)
    partial = Path(partial_name)
    try:
        partial.write_bytes(fetch(url))
        if digest(partial) != checksum:
            raise RuntimeError(f'SHA-256 verification failed for {name}')
        partial.replace(cached)
    finally:
        partial.unlink(missing_ok=True)
    return cached


def server_jar(cache, plan):
    return cached_download(cache, f'folia-{plan["version"]}-{plan["build"]}.jar',
                           plan['url'], plan['sha256'])


def proxy_jar(cache):
    return cached_download(cache, f'ViaProxy-{VIA_VERSION}.jar',
                           f'https://github.com/ViaVersion/ViaProxy/releases/download/v{VIA_VERSION}/ViaProxy-{VIA_VERSION}.jar',
                           VIA_SHA256)


def server_plan(path, selected):
    if not path:
        return None
    if len(selected) != 1:
        raise ValueError('A cache plan must correspond to exactly one selected version')
    plan = json.loads(path.read_text())
    if (plan['version'] != selected[0] or type(plan['build']) is not int
            or not re.fullmatch(r'[0-9a-f]{64}', plan['sha256'])):
        raise ValueError('Cache plan does not match the selected Folia version')
    return plan


def run_target(version, jar, fixture, cache, plan=None):
    target = ROOT / 'build' / version
    if target.exists():
        shutil.rmtree(target)
    server = target / 'server'
    server.mkdir(parents=True)
    result = {'version': version, 'status': 'PROVISIONING FAILURE', 'plugin_sha256': digest(jar),
              'passed': 0, 'failed': 0, 'skipped': 0, 'timestamp': datetime.datetime.now(datetime.timezone.utc).isoformat()}
    try:
        plan = plan or latest_server(version)
        result.update(server_build=plan['build'], channel=plan.get('channel'), server_sha256=plan['sha256'])
        cached = server_jar(cache, plan)
        java_major = 25 if version.startswith('26.') else (17 if version == '1.19.4' else 21)
        java = java_for(java_major)
        result['java'] = java_major
        shutil.copy2(cached, server / 'server.jar')
        plugin_dir = server / 'plugins/BetterRTP'
        plugin_dir.mkdir(parents=True)
        shutil.copy2(jar, server / 'plugins/BetterRTP.jar')
        shutil.copy2(fixture, server / 'plugins/FoliaTestFixture.jar')
        # Use the same base fixture as Spigot/Paper; flat terrain supplies safe destinations.
        config = (REPO / 'tests/compatibility/src/serverTest/server/plugins/BetterRTP/config.yml').read_text()
        config = config.replace('    Time: 0\n', '    Time: 3\n').replace('  MinY: 0\n', '  MinY: -64\n')
        (plugin_dir / 'config.yml').write_text(config)
        (server / 'plugins/bStats').mkdir()
        (server / 'plugins/bStats/config.yml').write_text('enabled: false\n')
        port = free_port()
        (server / 'eula.txt').write_text('eula=true\n')
        (server / 'server.properties').write_text(f'''server-ip=127.0.0.1
server-port={port}
online-mode=false
white-list=false
enforce-whitelist=false
enforce-secure-profile=false
enable-rcon=false
level-type=minecraft:flat
generator-settings={{"biome":"minecraft:plains","layers":[{{"block":"minecraft:bedrock","height":1}},{{"block":"minecraft:dirt","height":2}},{{"block":"minecraft:grass_block","height":1}}]}}
generate-structures=false
level-seed=732019
view-distance=3
simulation-distance=3
spawn-protection=0
allow-nether=false
spawn-monsters=false
spawn-animals=false
max-players=12
''')
        (server / 'bukkit.yml').write_text('settings:\n  allow-end: false\n  connection-throttle: 0\n')
        (server / 'config').mkdir()
        (server / 'config/paper-global.yml').write_text('threaded-regions:\n  threads: 2\n')
        cfg = {'version': 1, 'environment': {'name': f'folia-{version}', 'mode': 'folia', 'runtime': {'package': (ROOT / 'environment.js').as_uri()}, 'config': {
            'serverJar': str(server / 'server.jar'), 'serverDir': str(server), 'javaPath': java,
            'jvmArgs': ['-Xms512M', '-Xmx2G', '-XX:ActiveProcessorCount=4'],
            'minecraftVersion': version, 'host': '127.0.0.1', 'port': port,
            'console': 'stdin'}},
            'tests': {'dir': str(ROOT / 'tests'), 'timeoutMs': 60000},
            'reports': {'json': str(target / 'tests.json'), 'junit': str(target / 'junit.xml')}}
        result['client_protocol'] = version
        if version in ('26.2', '26.3'):
            proxy = proxy_jar(cache)
            proxy_dir = target / 'proxy'
            proxy_dir.mkdir()
            proxy_port = free_port()
            while proxy_port == port:
                proxy_port = free_port()
            cfg['environment']['config']['proxy'] = {
                'jar': str(proxy), 'dir': str(proxy_dir), 'port': proxy_port,
                'java': java_for(21), 'clientVersion': '26.1' if version == '26.3' else '1.21.11'}
            result.update(client_protocol=cfg['environment']['config']['proxy']['clientVersion'], viaproxy_version=VIA_VERSION, viaproxy_sha256=VIA_SHA256)
        if version == '26.3':
            cfg['plugins'] = [{'specifier': (ROOT / 'client-tick.js').as_uri()}]
            result['client_tick_workaround'] = 'mineflayer#4189'
        (target / 'runner.json').write_text(json.dumps(cfg, indent=2))
        env = dict(os.environ, BETTERRTP_TEST_SERVER=str(server))
        print(f'Folia {version}, build {plan["build"]}, Java {java_major}: running', flush=True)
        result['status'] = 'RUNNER FAILURE'
        with (target / 'runner.log').open('w') as output:
            child = subprocess.Popen(['node', str(ROOT / 'node_modules/@plugwright/runner/dist/cli.js'),
                                      '--config', str(target / 'runner.json')], cwd=ROOT, env=env,
                                     stdin=subprocess.PIPE, stdout=output, stderr=subprocess.STDOUT, start_new_session=True)
            try:
                code = child.wait(timeout=900)
            except BaseException:
                os.killpg(child.pid, signal.SIGTERM)
                try:
                    child.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    os.killpg(child.pid, signal.SIGKILL)
                    child.wait()
                raise
        result['exit_code'] = code
        if (target / 'tests.json').exists():
            summary = json.loads((target / 'tests.json').read_text())['summary']
            result.update({k: summary[k] for k in ('passed', 'failed', 'skipped')})
            result['status'] = 'PASS' if code == 0 and summary['total'] == EXPECTED_TESTS and summary['passed'] == EXPECTED_TESTS and not summary['skipped'] else 'FAIL'
        log = (target / 'runner.log').read_text(errors='replace')
        latest = server / 'logs/latest.log'
        if latest.exists():
            log += latest.read_text(errors='replace')
        patterns = [r'Error occurred while enabling BetterRTP', r'Could not load.*BetterRTP', r'Error occurred while enabling FoliaTestFixture',
                    r'Could not pass event .* to FoliaTestFixture', r'\bat rtptest\.',
                    r'\bat (?:\S*/)?me\.SuperRonanCraft\.BetterRTP\.',
                    r'Task #.* for BetterRTP .* generated an exception',
                    r'Could not pass event .* to BetterRTP', r'Thread .* failed main thread check',
                    r'Cannot read world asynchronously', r'Cannot access entity.*off-main']
        errors = sorted(set(line for line in log.splitlines() if any(re.search(p, line) for p in patterns)))
        if errors:
            result['status'] = 'RUNTIME ERROR'
            result['log_errors'] = errors
    except Exception as error:
        result['error'] = str(error)
    (target / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
    print(f'Folia {version}: {result["status"]} ({result["passed"]}/{EXPECTED_TESTS})', flush=True)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--accept-eula', action='store_true')
    parser.add_argument('--version', action='append', choices=versions())
    parser.add_argument('--jar', type=Path, help='Use an existing shaded JAR instead of building with Maven')
    parser.add_argument('--maven-offline', action='store_true')
    parser.add_argument('--fixture-jar', type=Path, help='Reuse the already compiled test fixture')
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument('--write-cache-plan', type=Path, help='Resolve the official build for one version; write its ID, URL and checksum')
    modes.add_argument('--prepare-cache', action='store_true', help='Download selected server JARs without launching Minecraft')
    modes.add_argument('--prepare-proxy', action='store_true', help='Download the shared ViaProxy JAR only')
    parser.add_argument('--cache-plan', type=Path, help='Use the official build metadata resolved earlier in this job')
    args = parser.parse_args()
    selected = args.version or versions()
    cache = Path(os.environ.get('FOLIA_TEST_CACHE', str(Path.home() / '.cache/betterrtp-folia')))
    cache.mkdir(parents=True, exist_ok=True)

    # Provisioning modes do not create worlds, start servers, or accept the EULA.
    if args.write_cache_plan:
        if len(selected) != 1 or args.cache_plan:
            parser.error('--write-cache-plan requires exactly one --version and no --cache-plan')
        plan = latest_server(selected[0])
        args.write_cache_plan.parent.mkdir(parents=True, exist_ok=True)
        args.write_cache_plan.write_text(json.dumps(plan, indent=2) + '\n')
        return 0
    plan = server_plan(args.cache_plan, selected)
    if args.prepare_proxy:
        if any(v in ('26.2', '26.3') for v in selected):
            proxy_jar(cache)
        return 0
    if args.prepare_cache:
        for version in selected:
            server_jar(cache, plan or latest_server(version))
            if version in ('26.2', '26.3'):
                proxy_jar(cache)
        return 0

    if not args.accept_eula:
        parser.error('Supply --accept-eula to accept https://aka.ms/MinecraftEULA for temporary servers')
    if not (ROOT / 'node_modules/@plugwright/runner/dist/cli.js').exists():
        parser.error('Run npm ci in tests/folia first')
    (ROOT / 'build/results.json').unlink(missing_ok=True)
    if args.jar:
        jar = args.jar.resolve(strict=True)
    else:
        subprocess.run(['mvn', '-B', *(['-o'] if args.maven_offline else []), '-pl', ':BetterRTP', 'clean', 'verify'], cwd=REPO, check=True)
        pom = ET.parse(REPO / 'BetterRTP-Core/pom.xml')
        version = pom.getroot().find('{http://maven.apache.org/POM/4.0.0}version').text
        jar = REPO / f'dist/BetterRTP-{version}.jar'
    if args.fixture_jar:
        fixture = args.fixture_jar.resolve(strict=True)
    else:
        subprocess.run(['mvn', '-B', *(['-o'] if args.maven_offline else []), '-f', str(ROOT / 'fixture/pom.xml'), 'clean', 'package'], check=True)
        fixture = ROOT / 'fixture/target/folia-fixture-1.0.jar'
    results = [run_target(v, jar, fixture, cache, plan) for v in selected]
    (ROOT / 'build/results.json').write_text(json.dumps(results, indent=2) + '\n')
    return 0 if all(r['status'] == 'PASS' for r in results) else 1


if __name__ == '__main__':
    (ROOT / 'build').mkdir(exist_ok=True)
    with (ROOT / 'build/run.lock').open('w') as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            sys.exit('Another Folia test invocation is running in this checkout')
        sys.exit(main())
