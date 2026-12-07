import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { createWriteStream } from 'node:fs';
import { createConnection } from 'node:net';
import { join } from 'node:path';

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

// Plugwright's custom environment API: old Folia cannot execute commands over RCON.
// Use the actual server console; assertions still await observable player/server state.
export default function foliaEnvironment(config) {
  let child, proxy, proxyLog, session, commands = Promise.resolve();
  const alive = () => child && child.exitCode === null && child.signalCode === null;
  const stopProxy = () => {
    if (proxy && proxy.exitCode === null) proxy.kill('SIGKILL');
    if (proxyLog) { proxy?.stdout.unpipe(proxyLog); proxy?.stderr.unpipe(proxyLog); proxyLog.end(); }
  };
  const kill = () => { if (alive()) child.kill('SIGKILL'); stopProxy(); };
  const channel = {
    output: 'full',
    async probe() { return alive(); },
    execute(command, timeout = 10000) {
      const action = commands.then(async () => {
        if (!alive()) throw new Error('Folia console is not running');
        if (/[\r\n]/.test(command)) throw new Error('Expected one console command');
        const start = session.consoleLog.length;
        const marker = `folia-test-${randomUUID()}`;
        child.stdin.write(`${command}\nminecraft:say ${marker}\n`);
        const deadline = Date.now() + timeout;
        while (!session.consoleLog.slice(start).some(line => line.includes(marker))) {
          if (!alive() || Date.now() >= deadline) throw new Error(`Console did not acknowledge: ${command}`);
          await sleep(50);
        }
        await sleep(150);
        return session.consoleLog.slice(start).filter(line => !line.includes(marker)).join('\n');
      });
      commands = action.catch(() => {});
      return action;
    }
  };
  return {
    id: 'folia',
    capabilities: { console: true, consoleOutput: 'full', op: true },
    connection() { return { host: config.host, port: config.proxy?.port ?? config.port, version: config.proxy?.clientVersion ?? config.minecraftVersion, auth: 'offline' }; },
    console() { return channel; },
    async setup(currentSession) {
      session = currentSession;
      console.log(`Starting Folia ${config.minecraftVersion}`);
      child = spawn(config.javaPath, [...config.jvmArgs, '-jar', config.serverJar, '--nogui'], {
        cwd: config.serverDir, stdio: ['pipe', 'pipe', 'pipe']
      });
      let spawnError;
      child.on('error', error => { spawnError = error; });
      child.stdin.on('error', () => {});
      child.stdout.on('data', data => session.writeConsoleOutput(data));
      child.stderr.on('data', data => session.writeConsoleOutput(data));
      process.on('exit', kill);
      process.on('SIGTERM', () => { kill(); process.exit(1); });
      process.on('SIGINT', () => { kill(); process.exit(130); });
      const deadline = Date.now() + 240000;
      while (!session.consoleLog.some(line => line.includes('Done ('))) {
        if (spawnError) throw spawnError;
        if (!alive()) throw new Error(`Folia exited during startup (${child.exitCode})`);
        if (Date.now() >= deadline) throw new Error('Folia startup timed out');
        await sleep(100);
      }
      await sleep(3000);
      if (config.proxy) {
        const p = config.proxy;
        console.log(`Starting ViaProxy for ${p.clientVersion} bots -> Folia ${config.minecraftVersion}`);
        proxyLog = createWriteStream(join(p.dir, 'proxy.log'));
        proxy = spawn(p.java, ['-Xmx512M', '-XX:ActiveProcessorCount=2', '-jar', p.jar, 'cli',
          '--bind-address', `127.0.0.1:${p.port}`, '--target-address', `127.0.0.1:${config.port}`,
          '--target-version', config.minecraftVersion, '--auth-method', 'NONE',
          '--chat-signing', 'false', '--log-ips', 'false'], { cwd: p.dir, stdio: ['pipe', 'pipe', 'pipe'] });
        let proxyError;
        proxy.on('error', error => { proxyError = error; });
        proxy.stdout.pipe(proxyLog, { end: false });
        proxy.stderr.pipe(proxyLog, { end: false });
        const readyBy = Date.now() + 60000;
        while (true) {
          if (proxyError) throw proxyError;
          if (proxy.exitCode !== null || Date.now() > readyBy) throw new Error('ViaProxy failed to start; see proxy/proxy.log');
          const ready = await new Promise(resolve => {
            const socket = createConnection({ host: '127.0.0.1', port: p.port });
            socket.setTimeout(500);
            socket.once('connect', () => { socket.destroy(); resolve(true); });
            socket.once('error', () => { socket.destroy(); resolve(false); });
            socket.once('timeout', () => { socket.destroy(); resolve(false); });
          });
          if (ready) break;
          await sleep(100);
        }
      }
    },
    async teardown() {
      stopProxy();
      if (alive()) {
        child.stdin.write('stop\n');
        const deadline = Date.now() + 30000;
        while (alive() && Date.now() < deadline) await sleep(100);
        if (alive()) { kill(); throw new Error('Folia did not stop within 30 seconds'); }
      }
      process.removeListener('exit', kill);
      if (child && child.exitCode !== 0) throw new Error(`Folia exited abnormally (${child.exitCode}, ${child.signalCode})`);
    }
  };
}
