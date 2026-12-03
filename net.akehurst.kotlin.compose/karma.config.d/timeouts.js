// Shared Karma settings for the JS and wasm browser tests of every module (see project-conventions).
// Some layout tests take longer than Mocha's default of 2 seconds in the browser.
config.client = config.client || {};
config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 120000 });
config.set({ browserNoActivityTimeout: 180000 });
