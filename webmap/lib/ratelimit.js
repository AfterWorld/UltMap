'use strict';
// Token buckets: each key gets `capacity` requests, refilled at `perSecond`.
class RateLimiter {
  constructor(capacity, perSecond) {
    this.capacity = capacity;
    this.perSecond = perSecond;
    this.buckets = new Map();
  }

  allow(key) {
    const now = Date.now();
    let b = this.buckets.get(key);
    if (!b) {
      b = { tokens: this.capacity, at: now };
      this.buckets.set(key, b);
      if (this.buckets.size > 10_000) this.buckets.clear(); // never grow without bound
    }
    b.tokens = Math.min(this.capacity, b.tokens + ((now - b.at) / 1000) * this.perSecond);
    b.at = now;
    if (b.tokens < 1) return false;
    b.tokens -= 1;
    return true;
  }
}

module.exports = { RateLimiter };
