import { test, expect } from '@plugwright/runner';
import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { join } from 'node:path';

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
async function until(predicate, message, timeout = 20000) {
  const end = Date.now() + timeout;
  while (!predicate()) {
    assert.ok(Date.now() < end, message);
    await sleep(100);
  }
}
async function prepare(player, x = 2048) {
  await player.deOp();
  await player.setGameMode('creative');
  await player.teleport(x, -60, 2048);
  await until(() => Math.abs(player.bot.entity.position.x - x) < 2, 'Bot must reach its distant source region');
  await sleep(1500); // Allow join/cooldown data loading before the command.
  player.clearMessages();
}
async function destination(player) {
  await expect(player).toHaveReceivedMessage("You have been tp'd to", { timeout: 25000 });
  await until(() => Math.abs(player.bot.entity.position.x) <= 25 && Math.abs(player.bot.entity.position.z) <= 25,
    'RTP must deliver the player to the destination region');
  const pos = player.bot.entity.position;
  assert.ok(Math.max(Math.abs(pos.x), Math.abs(pos.z)) >= 7, 'Minimum radius');
  await until(() => player.bot.blockAt(pos.offset(0, -1, 0)) !== null, 'Destination chunk must reach client');
  assert.equal(player.bot.blockAt(pos.offset(0, -1, 0)).boundingBox, 'block', 'Solid ground');
  assert.equal(player.bot.blockAt(pos).boundingBox, 'empty', 'Clear feet');
  assert.equal(player.bot.blockAt(pos.offset(0, 1, 0)).boundingBox, 'empty', 'Clear head');
}

test('startup resources and command aliases', async ({ player }) => {
  const dir = join(process.env.BETTERRTP_TEST_SERVER, 'plugins/BetterRTP');
  for (const file of ['config.yml', 'effects.yml', 'economy.yml', 'lang/en.yml']) assert.ok(existsSync(join(dir, file)), file);
  await player.makeOp();
  try {
    for (const alias of ['betterrtp', 'rtp', 'brtp', 'randomtp', 'wild', 'wildtp']) {
      player.clearMessages();
      player.chat(`/${alias} version`);
      await expect(player).toHaveReceivedMessage('BetterRTP');
    }
  } finally { await player.deOp(); }
});

test('non-op player cannot reload plugin', async ({ player }) => {
  await player.deOp();
  player.clearMessages();
  player.chat('/rtp reload');
  await expect(player).toHaveReceivedMessage("don't have permission");
});

test('cross-region RTP finds safe destination and enforces cooldown', async ({ player }) => {
  await prepare(player);
  player.chat('/rtp');
  await destination(player);
  const position = player.bot.entity.position.clone();
  player.clearMessages();
  player.chat('/rtp');
  await expect(player).toHaveReceivedMessage("can't rtp for another");
  await sleep(500);
  assert.ok(player.bot.entity.position.distanceTo(position) < 1, 'Cooldown prevents another teleport');
});

test('console can force cross-region RTP with flags', async ({ player, server }) => {
  await prepare(player);
  await server.execute(`rtp player ${player.username} world NODELAY NOCOOLDOWN IGNORECOOLDOWN IGNOREMONEY IGNOREHUNGER`);
  await destination(player);
});

test('three distant players RTP concurrently', async ({ player, createPlayer }) => {
  const players = [player, await createPlayer(), await createPlayer()];
  for (let i = 0; i < players.length; i++) await prepare(players[i], 2048 + i * 4096);
  for (const p of players) p.chat('/rtp');
  await Promise.all(players.map(destination));
  for (const p of players) { p.clearMessages(); p.chat('/rtp'); }
  await Promise.all(players.map(p => expect(p).toHaveReceivedMessage("can't rtp for another")));
});

test('movement cancels delayed RTP', async ({ player }) => {
  await prepare(player);
  player.chat('/rtp');
  await expect(player).toHaveReceivedMessage('Teleporting in');
  player.bot.setControlState('forward', true);
  try { await expect(player).toHaveReceivedMessage('RTP was cancelled'); }
  finally { player.bot.clearControlStates(); }
  await sleep(4000);
  assert.ok(player.bot.entity.position.x > 1000, 'Cancelled task must not teleport');
});

test('reload cancels delayed RTP and permits a fresh request', async ({ player, server }) => {
  await prepare(player);
  player.chat('/rtp');
  await expect(player).toHaveReceivedMessage('Teleporting in');
  await server.execute('rtp reload');
  await expect(server).toHaveReceivedMessage('Config reloaded successfully', { timeout: 10000 });
  await sleep(4000);
  assert.ok(player.bot.entity.position.x > 1000, 'Reload must cancel the old teleport');
  player.clearMessages();
  player.chat('/rtp');
  await destination(player);
});

test('disconnect cancels delayed RTP and reconnect can RTP', async ({ player }) => {
  await prepare(player);
  player.chat('/rtp');
  await expect(player).toHaveReceivedMessage('Teleporting in');
  player.bot.quit();
  await sleep(4000);
  await player.rejoin();
  await sleep(1500);
  assert.ok(player.bot.entity.position.x > 1000, 'Disconnected request must not teleport');
  player.clearMessages();
  player.chat('/rtp');
  await destination(player);
});
