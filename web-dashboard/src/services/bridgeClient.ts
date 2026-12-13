import type {
  AccessState,
  BackupRecord,
  CrDroidInspectionReport,
  DeviceTelemetry,
  InstalledGameInfo,
  NetworkProbeResult,
  RepairExecutionResult,
  ScanReport,
} from '../types/nexus';

export interface BridgeConfig {
  baseUrl: string;
  token: string;
}

export class NexusBridgeClient {
  private config: BridgeConfig;

  constructor(config: BridgeConfig = { baseUrl: 'http://127.0.0.1:8765', token: '' }) {
    this.config = config;
  }

  updateConfig(config: BridgeConfig) {
    this.config = config;
  }

  private async request<T>(method: 'GET' | 'POST', path: string): Promise<T> {
    if (!this.config.token.trim()) {
      throw new Error('Bridge session token not configured.');
    }
    const res = await fetch(`${this.config.baseUrl}${path}`, {
      method,
      headers: {
        'X-Nexus-Token': this.config.token.trim(),
        'Content-Type': 'application/json',
      },
    });
    if (!res.ok) {
      const txt = await res.text();
      throw new Error(`Bridge HTTP ${res.status}: ${txt}`);
    }
    return res.json() as Promise<T>;
  }

  ping() {
    return this.request<{ status: string; version: string }>('GET', '/api/health');
  }
  getAccess() {
    return this.request<AccessState>('GET', '/api/access');
  }
  getTelemetry() {
    return this.request<DeviceTelemetry>('GET', '/api/telemetry');
  }
  runScan() {
    return this.request<ScanReport>('POST', '/api/scan');
  }
  inspectCrDroid() {
    return this.request<CrDroidInspectionReport>('GET', '/api/crdroid/inspect');
  }
  listBackups() {
    return this.request<BackupRecord[]>('GET', '/api/backups');
  }
  runNetworkProbe(host: string) {
    return this.request<NetworkProbeResult>('POST', `/api/network/probe?host=${encodeURIComponent(host)}`);
  }
  listGames() {
    return this.request<InstalledGameInfo[]>('GET', '/api/games');
  }
  executeRepair(actionId: string) {
    return this.request<RepairExecutionResult>('POST', `/api/repair/execute?actionId=${encodeURIComponent(actionId)}`);
  }
  restoreBackup(backupId: string) {
    return this.request<RepairExecutionResult>('POST', `/api/repair/restore?backupId=${encodeURIComponent(backupId)}`);
  }
}

/**
 * Browser-only real diagnostics (zero fabricated Android values).
 * Used strictly when ADB Companion Bridge is disconnected.
 */
export async function runBrowserLatencyProbe(url = 'https://cloudflare-dns.com/dns-query'): Promise<{
  reachable: boolean;
  samplesMs: number[];
  avgMs: number | null;
  jitterMs: number | null;
  lossPct: number;
}> {
  const count = 5;
  const samples: number[] = [];
  for (let i = 0; i < count; i++) {
    const start = performance.now();
    try {
      await fetch(url, { mode: 'no-cors', cache: 'no-store' });
      samples.push(Math.round((performance.now() - start) * 10) / 10);
    } catch {
      // recorded as probe failure
    }
  }
  const avgMs = samples.length ? Math.round((samples.reduce((a, b) => a + b, 0) / samples.length) * 10) / 10 : null;
  const jitterMs =
    samples.length >= 2
      ? Math.round(
          (samples.slice(1).reduce((acc, v, idx) => acc + Math.abs(v - samples[idx]), 0) / (samples.length - 1)) * 10
        ) / 10
      : null;

  return {
    reachable: samples.length > 0,
    samplesMs: samples,
    avgMs,
    jitterMs,
    lossPct: Math.round(((count - samples.length) / count) * 1000) / 10,
  };
}
