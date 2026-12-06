// PM2: pm2 start ecosystem.config.cjs && pm2 save
module.exports = {
  apps: [{
    name: 'ultmap-web',
    script: 'server.js',
    cwd: __dirname,
    max_memory_restart: '600M',
    kill_timeout: 10000, // give it time to save map data on restart
    env: { NODE_ENV: 'production' },
  }],
};
