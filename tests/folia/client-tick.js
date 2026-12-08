// Mineflayer 4.39.0 omits tick_end; 26.3 rejects the second position packet without it.
// Scoped to 26.3 by run.py. Remove when a pinned upstream release fixes #4189.
// https://github.com/PrismarineJS/mineflayer/issues/4189
const patched = new WeakSet();
const movement = new Set(['position', 'position_look', 'look', 'flying']);
export default {
  name: 'betterrtp-client-tick',
  apiVersion: 1,
  onPlayerCreate(player) {
    const client = player.bot._client;
    if (patched.has(client)) return;
    patched.add(client);
    const write = client.write.bind(client);
    client.write = (name, packet) => {
      const result = write(name, packet);
      if (movement.has(name)) write('tick_end', {});
      return result;
    };
    write('tick_end', {});
  }
};
