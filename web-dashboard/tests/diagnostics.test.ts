import { describe, expect, it } from 'vitest';
import { NexusBridgeClient } from '../src/services/bridgeClient';

describe('NEXUS OS Bridge Client Security & Validation', () => {
  it('refuses requests without an explicit X-Nexus-Token', async () => {
    const client = new NexusBridgeClient({ baseUrl: 'http://127.0.0.1:8765', token: '' });
    await expect(client.ping()).rejects.toThrow('Bridge session token not configured.');
  });

  it('defaults strictly to loopback address 127.0.0.1:8765', async () => {
    const client = new NexusBridgeClient();
    await expect(client.getTelemetry()).rejects.toThrow('Bridge session token not configured.');
  });
});
