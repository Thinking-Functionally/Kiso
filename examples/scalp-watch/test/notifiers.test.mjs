import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { buildWorker, startMiniflare } from '../scripts/miniflare.mjs';

let runtime;
const outbound = [];

before(async () => {
  buildWorker();
  runtime = await startMiniflare({
    bindings: {
      NTFY_TOPIC: 'secret-topic',
      NTFY_TOKEN: 'ntfy-secret',
      TELEGRAM_BOT_TOKEN: '123:secret',
      TELEGRAM_CHAT_ID: '42',
      DISCORD_WEBHOOK_URL: 'https://discord.com/api/webhooks/1/discord-secret',
      SLACK_WEBHOOK_URL: 'https://hooks.slack.com/services/1/slack-secret',
      LINE_CHANNEL_ACCESS_TOKEN: 'line-secret',
      LINE_TO: 'U1',
      PUSHOVER_TOKEN: 'po-token',
      PUSHOVER_USER: 'po-user',
      WEBHOOK_URL: 'https://hook.example.test/v1/alerts',
      WEBHOOK_ALLOWLIST: 'https://hook.example.test',
      EMAIL_UPSTREAM_URL: 'https://mail.example.test/v1/send',
      EMAIL_UPSTREAM_TOKEN: 'mail-secret',
      EMAIL_TO: 'alerts@example.test',
    },
    outboundService: async (request) => {
      outbound.push({
        url: request.url,
        headers: Object.fromEntries(request.headers),
        body: await request.text(),
      });
      return new Response('ok', { status: 200 });
    },
  });
});

after(async () => runtime?.close());

test('all OpenBell notifier payloads preserve provider-specific semantics', async () => {
  const payload = {
    channels: ['ntfy', 'telegram', 'discord', 'slack', 'line', 'pushover', 'webhook', 'email'],
    title: '2330.TW 多頭突破 102.14',
    message: '做多 102.14\n停損 98.80',
    tags: ['red_circle'],
    priority: 4,
    click: 'https://example.test/chart',
  };
  const response = await runtime.dispatch('http://x/api/notify', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload),
  });
  const result = await response.json();
  assert.equal(result.ok, true, JSON.stringify(result));
  assert.equal(outbound.length, 8);

  const ntfy = outbound.find((item) => item.url === 'https://ntfy.sh/');
  assert.deepEqual(JSON.parse(ntfy.body), {
    topic: 'secret-topic',
    title: payload.title,
    message: payload.message,
    priority: 4,
    tags: ['red_circle'],
    click: payload.click,
  });
  assert.equal(ntfy.headers.authorization, 'Bearer ntfy-secret');

  const telegram = outbound.find((item) => item.url.includes('api.telegram.org'));
  assert.equal(telegram.url, 'https://api.telegram.org/bot123:secret/sendMessage');
  assert.equal(JSON.parse(telegram.body).disable_notification, false);
  assert.ok(JSON.parse(telegram.body).text.endsWith(payload.click));

  const discord = outbound.find((item) => item.url.includes('discord.com'));
  assert.equal(JSON.parse(discord.body).embeds[0].color, 0xE74C3C);
  assert.equal(JSON.parse(discord.body).embeds[0].url, payload.click);

  const slack = outbound.find((item) => item.url.includes('hooks.slack.com'));
  assert.ok(JSON.parse(slack.body).text.startsWith(`*${payload.title}*`));

  const line = outbound.find((item) => item.url.includes('api.line.me'));
  assert.equal(JSON.parse(line.body).to, 'U1');
  assert.equal(line.headers.authorization, 'Bearer line-secret');

  const pushover = outbound.find((item) => item.url.includes('pushover.net'));
  assert.equal(new URLSearchParams(pushover.body).get('priority'), '1');
  assert.equal(new URLSearchParams(pushover.body).get('url'), payload.click);

  const webhook = outbound.find((item) => item.url === 'https://hook.example.test/v1/alerts');
  assert.equal(JSON.parse(webhook.body).click, payload.click);
  assert.ok(JSON.parse(webhook.body).sent_at);

  const email = outbound.find((item) => item.url === 'https://mail.example.test/v1/send');
  assert.equal(JSON.parse(email.body).to, 'alerts@example.test');
  assert.equal(email.headers.authorization, 'Bearer mail-secret');
});

test('custom webhook cannot escape configured exact origin', async () => {
  const restricted = await startMiniflare({
    bindings: {
      WEBHOOK_URL: 'https://private.example.test/hook',
      WEBHOOK_ALLOWLIST: 'https://public.example.test',
    },
    outboundService: async () => new Response('ok', { status: 200 }),
  });
  const response = await restricted.dispatch('http://x/api/notify', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ channels: ['webhook'], title: 'x', message: 'y' }),
  });
  const result = await response.json();
  assert.equal(result.ok, false);
  assert.equal(result.results[0].error, 'notify-url-not-allowed');
  await restricted.close();
});
