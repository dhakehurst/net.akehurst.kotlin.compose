// Shared Karma settings for the JS and wasm browser tests of every module (see project-conventions).
// Some layout tests take longer than Mocha's default of 2 seconds in the browser.
config.client = config.client || {};
config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 120000 });
// A long synchronous test (the conformance corpus) keeps the browser from answering Karma's pings, so allow the
// browser to stay silent as long as one test may run before Karma counts it as disconnected.
config.set({ browserNoActivityTimeout: 180000, pingTimeout: 120000, browserDisconnectTimeout: 120000 });
