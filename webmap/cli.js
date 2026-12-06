#!/usr/bin/env node
'use strict';
// Admin commands for the UltMap web map. Run them in this folder on the VPS.
const path = require('node:path');
const fs = require('node:fs');
const { Config } = require('./lib/config');

const FILE = path.join(__dirname, 'config.json');
const [cmd, ...args] = process.argv.slice(2);

function load() {
  if (!fs.existsSync(FILE)) {
    console.error('No config yet. Run: node cli.js init "World name" https://map.opcdiscord.com');
    process.exit(1);
  }
  return new Config(FILE);
}

const help = `UltMap web map

  node cli.js init "<world name>" <public url>   First-time setup (creates config.json)
  node cli.js add-friend <MinecraftName>        Make an upload token for a friend (shown once)
  node cli.js remove-friend <MinecraftName>     Revoke a friend's token and hide their markers
  node cli.js list                              Show friends who can upload
  node cli.js link                              Print the private viewing link to share
  node cli.js new-link                          Make a new private link (the old one stops working)

After changing friends or the link, restart:  pm2 restart ultmap-web`;

try {
  switch (cmd) {
    case 'init': {
      if (fs.existsSync(FILE)) throw new Error('config.json already exists. Delete it to start over.');
      Config.create(FILE, { worldName: args[0], publicUrl: args[1] });
      const c = new Config(FILE);
      console.log(`Created config.json for "${c.worldName}".`);
      console.log(`Private link: ${c.viewerLink()}`);
      console.log('Next: node cli.js add-friend <YourMinecraftName>');
      break;
    }
    case 'add-friend': {
      if (!args[0]) throw new Error('Usage: node cli.js add-friend <MinecraftName>');
      const token = load().addFriend(args[0]);
      console.log(`Upload token for ${args[0]} (copy it now, it is not stored and can't be shown again):\n\n  ${token}\n`);
      console.log(`They paste it into UltMap: Y > Settings > Web map. Then run: pm2 restart ultmap-web`);
      break;
    }
    case 'remove-friend': {
      if (!args[0]) throw new Error('Usage: node cli.js remove-friend <MinecraftName>');
      const c = load();
      c.removeFriend(args[0]);
      const { Markers } = require('./lib/markers');
      new Markers(c.dataDir).forget(args[0]);
      console.log(`${args[0]} can no longer upload. Run: pm2 restart ultmap-web`);
      break;
    }
    case 'list': {
      const c = load();
      if (!c.friends.length) console.log('No friends yet. Add one with: node cli.js add-friend <MinecraftName>');
      for (const f of c.friends) console.log(`${f.name.padEnd(17)} added ${f.created.slice(0, 10)}`);
      break;
    }
    case 'link':
      console.log(load().viewerLink());
      break;
    case 'new-link': {
      const c = load();
      c.rotateViewerKey();
      console.log(`New private link (everyone needs this one now):\n${c.viewerLink()}\nRun: pm2 restart ultmap-web`);
      break;
    }
    default:
      console.log(help);
  }
} catch (e) {
  console.error(e.message);
  process.exit(1);
}
