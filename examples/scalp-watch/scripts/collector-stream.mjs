import { buildStreamSubscriptions, normalizeStreamEvents } from './collector-core.mjs';

export class HyperliquidStreamCollector {
  constructor({
    url,
    markets = [],
    WebSocketImpl = globalThis.WebSocket,
    now = Date.now,
    onEvents,
    onState = () => {},
    reconnect = true,
  }) {
    if (typeof WebSocketImpl !== 'function') {
      throw new Error('websocket-client-unavailable');
    }
    this.url = url;
    this.markets = markets;
    this.WebSocketImpl = WebSocketImpl;
    this.now = now;
    this.onEvents = onEvents;
    this.onState = onState;
    this.reconnect = reconnect;
    this.socket = null;
    this.stopped = true;
    this.reconnectAttempt = 0;
    this.reconnectTimer = null;
    this.metrics = {
      connected: 0,
      connects: 0,
      disconnects: 0,
      receivedFrames: 0,
      capturedEvents: 0,
      invalidFrames: 0,
      callbackErrors: 0,
      lastConnectedAt: null,
      lastFrameAt: null,
      lastError: null,
    };
  }

  start() {
    if (!this.stopped && this.socket) return;
    this.stopped = false;
    this.connect();
  }

  stop() {
    this.stopped = true;
    clearTimeout(this.reconnectTimer);
    this.reconnectTimer = null;
    this.socket?.close();
    this.socket = null;
    this.metrics.connected = 0;
  }

  setMarkets(markets) {
    const previous = this.markets.map((market) => market.providerSymbol).sort().join(',');
    const next = markets.map((market) => market.providerSymbol).sort().join(',');
    this.markets = markets;
    if (!this.stopped && previous !== next) {
      this.socket?.close();
      if (!this.socket) this.scheduleReconnect(0);
    }
  }

  connect() {
    if (this.stopped) return;
    const socket = new this.WebSocketImpl(this.url);
    this.socket = socket;
    socket.onopen = () => {
      if (socket !== this.socket || this.stopped) {
        socket.close();
        return;
      }
      this.reconnectAttempt = 0;
      this.metrics.connected = 1;
      this.metrics.connects += 1;
      this.metrics.lastConnectedAt = this.now();
      this.metrics.lastError = null;
      for (const subscription of buildStreamSubscriptions(this.markets)) {
        socket.send(JSON.stringify({ method: 'subscribe', subscription }));
      }
      this.onState(this.metrics);
    };
    socket.onmessage = (event) => this.handleMessage(event.data);
    socket.onerror = (error) => {
      this.metrics.lastError = error?.message ?? String(error?.type ?? 'websocket-error');
      this.onState(this.metrics);
    };
    socket.onclose = () => {
      if (socket !== this.socket) return;
      this.socket = null;
      this.metrics.connected = 0;
      this.metrics.disconnects += 1;
      this.onState(this.metrics);
      this.scheduleReconnect();
    };
  }

  handleMessage(data) {
    this.metrics.receivedFrames += 1;
    this.metrics.lastFrameAt = this.now();
    try {
      const message = typeof data === 'string'
        ? JSON.parse(data)
        : JSON.parse(Buffer.from(data).toString('utf8'));
      const events = normalizeStreamEvents(message, this.now());
      if (!events.length) return;
      this.metrics.capturedEvents += events.length;
      this.onEvents(events);
      this.onState(this.metrics);
    } catch (error) {
      this.metrics.invalidFrames += 1;
      this.metrics.lastError = error?.message ?? String(error);
      this.onState(this.metrics);
    }
  }

  scheduleReconnect(delayOverride) {
    if (this.stopped || !this.reconnect || this.reconnectTimer) return;
    const delay = delayOverride ?? Math.min(30_000, 1000 * 2 ** this.reconnectAttempt);
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect();
    }, delay);
    this.reconnectTimer.unref?.();
  }
}
