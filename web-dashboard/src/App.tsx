import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  Cpu,
  Download,
  FileCode2,
  Gamepad2,
  KeyRound,
  Network,
  RefreshCw,
  ShieldCheck,
  Sun,
  Moon,
  Wrench,
} from 'lucide-react';
import { NexusBridgeClient, runBrowserLatencyProbe } from './services/bridgeClient';
import { APP_VERSION, checkForVerifiedUpdate, type ReleaseInfo } from './services/updateService';
import { RepairWorkflowModal } from './components/RepairWorkflowModal';
import type {
  AccessState,
  BackupRecord,
  CrDroidInspectionReport,
  DeviceTelemetry,
  DiagnosticFinding,
  InstalledGameInfo,
  NetworkProbeResult,
  ScanReport,
} from './types/nexus';

type Tab = 'dashboard' | 'scanner' | 'repair' | 'crdroid' | 'network' | 'games' | 'access' | 'updates';

const formatBytes = (bytes: number) => `${(bytes / 1e9).toFixed(2)} GB`;

export default function App() {
  const [theme, setTheme] = useState<'dark' | 'light'>('dark');
  const [tab, setTab] = useState<Tab>('dashboard');

  const [bridgeUrl, setBridgeUrl] = useState('http://127.0.0.1:8765');
  const [bridgeToken, setBridgeToken] = useState('');
  const [connected, setConnected] = useState(false);
  const [connectionError, setConnectionError] = useState<string | null>(null);

  const client = useMemo(() => new NexusBridgeClient({ baseUrl: bridgeUrl, token: bridgeToken }), [bridgeUrl, bridgeToken]);

  const [telemetry, setTelemetry] = useState<DeviceTelemetry | null>(null);
  const [access, setAccess] = useState<AccessState | null>(null);
  const [scanReport, setScanReport] = useState<ScanReport | null>(null);
  const [crDroidReport, setCrDroidReport] = useState<CrDroidInspectionReport | null>(null);
  const [backups, setBackups] = useState<BackupRecord[]>([]);
  const [netProbe, setNetProbe] = useState<NetworkProbeResult | null>(null);
  const [browserProbe, setBrowserProbe] = useState<Awaited<ReturnType<typeof runBrowserLatencyProbe>> | null>(null);
  const [probeHost, setProbeHost] = useState('1.1.1.1');
  const [games, setGames] = useState<InstalledGameInfo[]>([]);
  const [selectedGame, setSelectedGame] = useState<InstalledGameInfo | null>(null);
  const [releaseInfo, setReleaseInfo] = useState<ReleaseInfo | null>(null);
  const [activeRepairFinding, setActiveRepairFinding] = useState<DiagnosticFinding | null>(null);
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark');
  }, [theme]);

  const connectBridge = async () => {
    setBusyAction('connect');
    setConnectionError(null);
    try {
      await client.ping();
      const [tel, acc, bkp] = await Promise.all([client.getTelemetry(), client.getAccess(), client.listBackups()]);
      setTelemetry(tel);
      setAccess(acc);
      setBackups(bkp);
      setConnected(true);
    } catch (err) {
      setConnected(false);
      setConnectionError(err instanceof Error ? err.message : 'Failed to connect to Android Companion bridge.');
    } finally {
      setBusyAction(null);
    }
  };

  const refreshTelemetry = async () => {
    if (!connected) return;
    setBusyAction('refresh');
    try {
      const [tel, acc] = await Promise.all([client.getTelemetry(), client.getAccess()]);
      setTelemetry(tel);
      setAccess(acc);
    } finally {
      setBusyAction(null);
    }
  };

  const handleRunScan = async () => {
    if (!connected) return;
    setBusyAction('scan');
    try {
      const report = await client.runScan();
      setScanReport(report);
    } finally {
      setBusyAction(null);
    }
  };

  const handleInspectCrDroid = async () => {
    if (!connected) return;
    setBusyAction('crdroid');
    try {
      const [report, bkp] = await Promise.all([client.inspectCrDroid(), client.listBackups()]);
      setCrDroidReport(report);
      setBackups(bkp);
    } finally {
      setBusyAction(null);
    }
  };

  const handleNetworkTest = async () => {
    setBusyAction('network');
    try {
      if (connected) {
        const res = await client.runNetworkProbe(probeHost);
        setNetProbe(res);
      } else {
        const res = await runBrowserLatencyProbe();
        setBrowserProbe(res);
      }
    } finally {
      setBusyAction(null);
    }
  };

  const handleLoadGames = async () => {
    if (!connected) return;
    setBusyAction('games');
    try {
      setGames(await client.listGames());
    } finally {
      setBusyAction(null);
    }
  };

  const handleRestoreBackup = async (backupId: string) => {
    if (!connected) return;
    setBusyAction(backupId);
    try {
      const res = await client.restoreBackup(backupId);
      setStatusNotice(`${res.message} (${res.verificationEvidence})`);
      await handleInspectCrDroid();
    } finally {
      setBusyAction(null);
    }
  };

  const handleCheckUpdate = async () => {
    setBusyAction('update');
    try {
      setReleaseInfo(await checkForVerifiedUpdate());
    } finally {
      setBusyAction(null);
    }
  };

  const navItems: { id: Tab; label: string; icon: React.ReactNode }[] = [
    { id: 'dashboard', label: 'Dashboard', icon: <Activity className="h-4 w-4" /> },
    { id: 'scanner', label: 'Scan Engine', icon: <Cpu className="h-4 w-4" /> },
    { id: 'repair', label: 'Repair Center', icon: <Wrench className="h-4 w-4" /> },
    { id: 'crdroid', label: 'crDroid Inspector', icon: <FileCode2 className="h-4 w-4" /> },
    { id: 'network', label: 'Network Lab', icon: <Network className="h-4 w-4" /> },
    { id: 'games', label: 'Game Diagnostics', icon: <Gamepad2 className="h-4 w-4" /> },
    { id: 'access', label: 'Access Control', icon: <KeyRound className="h-4 w-4" /> },
    { id: 'updates', label: 'Update Center', icon: <Download className="h-4 w-4" /> },
  ];

  const surface = theme === 'dark' ? 'bg-black text-neutral-100' : 'bg-[#F8F8F7] text-neutral-900';
  const card = theme === 'dark' ? 'border-neutral-800 bg-[#0A0A0A]' : 'border-neutral-200 bg-white';
  const muted = theme === 'dark' ? 'text-neutral-400' : 'text-neutral-500';
  const hairline = theme === 'dark' ? 'border-neutral-800' : 'border-neutral-200';

  return (
    <div className={`min-h-screen flex flex-col md:flex-row font-sans antialiased ${surface}`}>
      <aside className={`w-full md:w-60 border-b md:border-b-0 md:border-r ${hairline} p-5 flex flex-col justify-between`}>
        <div>
          <div className="flex items-center justify-between mb-8">
            <div>
              <h1 className="text-sm font-semibold tracking-[0.22em]">NEXUS OS</h1>
              <p className={`font-mono text-[10px] mt-0.5 ${muted}`}>SYSTEM DIAGNOSTICS · v{APP_VERSION}</p>
            </div>
            <button
              onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
              aria-label="Toggle theme"
              className={`p-1.5 rounded border ${hairline}`}
            >
              {theme === 'dark' ? <Sun className="h-3.5 w-3.5" /> : <Moon className="h-3.5 w-3.5" />}
            </button>
          </div>

          <nav className="space-y-1">
            {navItems.map((item) => (
              <button
                key={item.id}
                onClick={() => setTab(item.id)}
                className={`w-full flex items-center gap-3 px-3 py-2 rounded text-xs font-medium transition-colors ${
                  tab === item.id
                    ? theme === 'dark'
                      ? 'bg-neutral-900 text-white border border-neutral-800'
                      : 'bg-neutral-200/70 text-black border border-neutral-300'
                    : `${muted} hover:text-current`
                }`}
              >
                {item.icon}
                <span>{item.label}</span>
              </button>
            ))}
          </nav>
        </div>

        <div className={`mt-8 pt-4 border-t ${hairline} space-y-2`}>
          <div className="flex items-center gap-2 font-mono text-[11px]">
            <span className={`h-2 w-2 rounded-full ${connected ? 'bg-emerald-500' : 'bg-amber-500'}`} />
            <span>{connected ? 'ADB BRIDGE LIVE' : 'BROWSER PREVIEW'}</span>
          </div>
          <p className={`text-[11px] leading-relaxed ${muted}`}>
            {connected
              ? `Connected to ${telemetry?.model ?? 'Android Device'} (${access?.effectivePrivilege ?? 'NORMAL'})`
              : 'No native Android access in browser. Connect the Companion via ADB.'}
          </p>
        </div>
      </aside>

      <main className="flex-1 p-6 md:p-10 max-w-6xl w-full space-y-6">
        {statusNotice && (
          <div className={`rounded border ${hairline} p-3 flex items-center justify-between text-xs font-mono`}>
            <span>{statusNotice}</span>
            <button onClick={() => setStatusNotice(null)} className={muted}>
              DISMISS
            </button>
          </div>
        )}

        {tab === 'dashboard' && (
          <section className="space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div>
                <h2 className="text-lg font-medium">System Overview</h2>
                <p className={`text-xs mt-0.5 ${muted}`}>
                  {connected ? 'Live metrics queried from Android Companion APIs.' : 'Browser sandbox only — native Android metrics require ADB Bridge.'}
                </p>
              </div>
              {connected && (
                <button
                  onClick={refreshTelemetry}
                  disabled={busyAction === 'refresh'}
                  className={`inline-flex items-center gap-2 rounded border ${hairline} px-3 py-1.5 text-xs`}
                >
                  <RefreshCw className={`h-3.5 w-3.5 ${busyAction === 'refresh' ? 'animate-spin' : ''}`} />
                  Refresh
                </button>
              )}
            </div>

            {!connected && (
              <div className={`rounded-lg border ${card} p-5 space-y-3`}>
                <p className="font-mono text-xs uppercase tracking-wider">Connect Native Android Companion</p>
                <p className={`text-xs ${muted}`}>
                  Browser JavaScript cannot read Android kernel, battery temperature, or protected ROM files. Run{' '}
                  <code className="font-mono">adb forward tcp:8765 tcp:8765</code>, start the bridge in the Companion app, and enter its session token:
                </p>
                <div className="flex flex-col sm:flex-row gap-2">
                  <input
                    value={bridgeUrl}
                    onChange={(e) => setBridgeUrl(e.target.value)}
                    placeholder="http://127.0.0.1:8765"
                    className={`rounded border ${hairline} bg-transparent px-3 py-2 font-mono text-xs sm:w-56`}
                  />
                  <input
                    value={bridgeToken}
                    onChange={(e) => setBridgeToken(e.target.value)}
                    placeholder="32-char X-Nexus-Token from Android app"
                    className={`flex-1 rounded border ${hairline} bg-transparent px-3 py-2 font-mono text-xs`}
                  />
                  <button
                    onClick={connectBridge}
                    disabled={busyAction === 'connect'}
                    className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300"
                  >
                    {busyAction === 'connect' ? 'Connecting…' : 'Connect Bridge'}
                  </button>
                </div>
                {connectionError && <p className="font-mono text-xs text-red-400">{connectionError}</p>}
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
              {[
                ['Device Model', telemetry ? `${telemetry.manufacturer} ${telemetry.model}` : 'Requires Android Companion'],
                ['Android Version', telemetry ? `${telemetry.androidVersion} (API ${telemetry.sdkInt})` : 'Requires Android Companion'],
                ['ROM Identification', telemetry ? `${telemetry.romName} (${telemetry.romType})` : 'Requires Android Companion'],
                ['Kernel Version', telemetry ? telemetry.kernelVersion ?? 'Restricted by SELinux' : 'Requires Android Companion'],
                ['CPU Architecture', telemetry ? telemetry.cpuArchitecture : `Host Browser: ${navigator.hardwareConcurrency ?? 'N/A'} threads`],
                [
                  'Available RAM',
                  telemetry
                    ? `${formatBytes(telemetry.ramAvailableBytes)} / ${formatBytes(telemetry.ramTotalBytes)}`
                    : 'Requires Android Companion',
                ],
                [
                  'Internal Storage',
                  telemetry
                    ? `${formatBytes(telemetry.storageAvailableBytes)} free / ${formatBytes(telemetry.storageTotalBytes)}`
                    : 'Requires Android Companion',
                ],
                [
                  'Battery & Temp',
                  telemetry
                    ? `${telemetry.batteryLevelPct}% · ${telemetry.batteryTempC !== null ? `${telemetry.batteryTempC.toFixed(1)}°C` : 'N/A'} (${telemetry.batteryStatus})`
                    : 'Requires Android Companion',
                ],
                [
                  'Network & Thermal',
                  telemetry
                    ? `${telemetry.networkTransport}${telemetry.vpnActive ? ' + VPN' : ''} · Thermal: ${telemetry.thermalStatus}`
                    : `Browser Online: ${navigator.onLine ? 'Yes' : 'No'}`,
                ],
              ].map(([label, value]) => (
                <div key={label} className={`rounded-lg border ${card} p-4`}>
                  <p className={`font-mono text-[10px] uppercase tracking-wider ${muted}`}>{label}</p>
                  <p className="mt-2 font-mono text-sm break-all">{value}</p>
                </div>
              ))}
            </div>
          </section>
        )}

        {tab === 'scanner' && (
          <section className="space-y-6">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-medium">Real Diagnostic Scan Engine</h2>
                <p className={`text-xs mt-0.5 ${muted}`}>Independently inspects System, Network, Custom ROM, and Gaming readiness with verifiable evidence.</p>
              </div>
              <button
                disabled={!connected || busyAction === 'scan'}
                onClick={handleRunScan}
                className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300 disabled:opacity-40"
              >
                {busyAction === 'scan' ? 'Running Diagnostics…' : 'Execute Real Scan'}
              </button>
            </div>

            {!connected && (
              <div className={`rounded-lg border ${card} p-6 text-xs ${muted}`}>
                Android Companion bridge is disconnected. Connect via ADB on the Dashboard to run hardware, thermal, ROM, and socket diagnostics.
              </div>
            )}

            {scanReport && (
              <div className="space-y-4">
                <div className={`rounded-lg border ${card} p-4 flex flex-wrap justify-between font-mono text-xs`}>
                  <span>SCAN ID: {scanReport.scanId}</span>
                  <span>DURATION: {scanReport.durationMs} ms</span>
                  <span>FINDINGS: {scanReport.findings.length}</span>
                </div>

                {scanReport.findings.length === 0 ? (
                  <div className={`rounded-lg border ${card} p-6 flex items-center gap-3 text-sm`}>
                    <ShieldCheck className="h-4 w-4 text-emerald-500" />
                    <span>All System, Network, ROM, and Thermal checks passed within nominal thresholds.</span>
                  </div>
                ) : (
                  scanReport.findings.map((f) => (
                    <div key={f.id} className={`rounded-lg border ${card} p-5 space-y-2`}>
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-2">
                          <span className="font-mono text-[10px] px-2 py-0.5 rounded border border-neutral-700">{f.category}</span>
                          <span className="font-mono text-[10px] px-2 py-0.5 rounded border border-neutral-700">{f.severity}</span>
                          <h3 className="text-sm font-medium">{f.title}</h3>
                        </div>
                        {f.repairActionId && (
                          <button
                            onClick={() => setActiveRepairFinding(f)}
                            className="rounded bg-white text-black px-3 py-1 text-xs font-medium"
                          >
                            Open Repair
                          </button>
                        )}
                      </div>
                      <pre className={`rounded border ${hairline} p-2.5 font-mono text-xs overflow-x-auto ${muted}`}>{f.evidence}</pre>
                      <p className="text-xs">{f.explanation}</p>
                      <p className={`text-xs ${muted}`}>Recommendation: {f.recommendation} (Access: {f.requiredAccess})</p>
                    </div>
                  ))
                )}
              </div>
            )}
          </section>
        )}

        {tab === 'repair' && (
          <section className="space-y-6">
            <div>
              <h2 className="text-lg font-medium">Repair Center</h2>
              <p className={`text-xs mt-0.5 ${muted}`}>
                Workflow: SCAN → DETECT → EXPLAIN → BACKUP → CONFIRM → REPAIR → VERIFY. Only implemented, verifiable repairs display an action button.
              </p>
            </div>

            {!scanReport ? (
              <div className={`rounded-lg border ${card} p-6 text-xs ${muted}`}>
                Run a diagnostic scan in the Scan Engine first so every repair is backed by live device evidence.
              </div>
            ) : (
              <div className="space-y-4">
                {scanReport.findings.map((f) => (
                  <div key={f.id} className={`rounded-lg border ${card} p-5 flex flex-col md:flex-row md:items-center justify-between gap-4`}>
                    <div className="space-y-1.5">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-[10px] border border-neutral-700 px-1.5 py-0.5 rounded">{f.severity}</span>
                        <h3 className="text-sm font-medium">{f.title}</h3>
                      </div>
                      <p className={`font-mono text-xs ${muted}`}>{f.evidence}</p>
                      <p className="text-xs">{f.recommendation}</p>
                      <p className={`font-mono text-[11px] ${muted}`}>Required Permission: {f.requiredAccess}</p>
                    </div>
                    <div className="shrink-0">
                      {f.repairActionId ? (
                        <button
                          onClick={() => setActiveRepairFinding(f)}
                          className="rounded bg-white text-black px-4 py-2 text-xs font-medium"
                        >
                          Repair…
                        </button>
                      ) : (
                        <span className={`font-mono text-[11px] ${muted}`}>Manual Android Settings Required</span>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        )}

        {tab === 'crdroid' && (
          <section className="space-y-6">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-medium">crDroid &amp; Custom ROM Configuration Inspector</h2>
                <p className={`text-xs mt-0.5 ${muted}`}>Reads actual accessible build properties and config files; diffs against documented safe references.</p>
              </div>
              <button
                disabled={!connected || busyAction === 'crdroid'}
                onClick={handleInspectCrDroid}
                className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300 disabled:opacity-40"
              >
                {busyAction === 'crdroid' ? 'Inspecting…' : 'Inspect ROM Config'}
              </button>
            </div>

            {crDroidReport && (
              <div className="space-y-5">
                <div className={`rounded-lg border ${card} p-4 grid grid-cols-1 sm:grid-cols-3 gap-4 font-mono text-xs`}>
                  <div>
                    <span className={muted}>CRDROID DETECTED: </span>
                    <span>{crDroidReport.isCrDroidDetected ? 'YES' : 'NO'}</span>
                  </div>
                  <div>
                    <span className={muted}>VERSION: </span>
                    <span>{crDroidReport.crDroidVersion ?? 'N/A'}</span>
                  </div>
                  <div>
                    <span className={muted}>BUILD TYPE: </span>
                    <span>{crDroidReport.buildType ?? 'Unknown'}</span>
                  </div>
                </div>

                <div className={`rounded-lg border ${card} overflow-hidden`}>
                  <div className={`px-4 py-3 border-b ${hairline} font-mono text-xs`}>DETECTED ANOMALIES ({crDroidReport.anomalies.length})</div>
                  {crDroidReport.anomalies.length === 0 ? (
                    <p className={`p-4 text-xs ${muted}`}>No syntax errors or reference deviations detected in readable properties.</p>
                  ) : (
                    <div className="overflow-x-auto">
                      <table className="w-full text-left text-xs">
                        <thead className={`border-b ${hairline} font-mono text-[10px] uppercase ${muted}`}>
                          <tr>
                            <th className="p-3">Key</th>
                            <th className="p-3">Observed</th>
                            <th className="p-3">Safe Reference</th>
                            <th className="p-3">Source</th>
                            <th className="p-3">Action</th>
                          </tr>
                        </thead>
                        <tbody className={`divide-y ${hairline}`}>
                          {crDroidReport.anomalies.map((a, i) => (
                            <tr key={`${a.key}-${i}`}>
                              <td className="p-3 font-mono">{a.key}</td>
                              <td className="p-3 font-mono text-amber-400">{a.actualValue}</td>
                              <td className="p-3 font-mono text-emerald-400">{a.safeReferenceValue}</td>
                              <td className={`p-3 font-mono ${muted}`}>
                                {a.sourceFile}
                                {a.lineNumber ? `:${a.lineNumber}` : ''}
                              </td>
                              <td className="p-3">
                                {a.canModifyDirectly ? (
                                  <button
                                    onClick={() =>
                                      setActiveRepairFinding({
                                        id: `cr_${a.key}`,
                                        category: 'CUSTOM_ROM',
                                        title: `Restore ${a.key}`,
                                        severity: a.severity,
                                        evidence: `${a.sourceFile}: '${a.actualValue}' != '${a.safeReferenceValue}'`,
                                        explanation: a.explanation,
                                        recommendation: `Restore ${a.key} to '${a.safeReferenceValue}' after creating a verified backup.`,
                                        requiredAccess: 'SHIZUKU',
                                        repairActionId: `RESTORE_PROP:${a.key}:${a.safeReferenceValue}`,
                                        settingsIntentAction: null,
                                      })
                                    }
                                    className="rounded border border-neutral-600 px-2.5 py-1 text-[11px]"
                                  >
                                    Backup &amp; Restore
                                  </button>
                                ) : (
                                  <span className={`font-mono text-[10px] ${muted}`}>Read-only</span>
                                )}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                <div className="space-y-3">
                  {crDroidReport.files.map((file) => (
                    <details key={file.path} className={`rounded-lg border ${card} p-4`}>
                      <summary className="cursor-pointer font-mono text-xs flex justify-between">
                        <span>{file.path}</span>
                        <span className={muted}>{file.readable ? `${file.lineCount} lines` : file.errorReason}</span>
                      </summary>
                      {file.contentPreview && (
                        <pre className={`mt-3 max-h-64 overflow-auto rounded border ${hairline} p-3 font-mono text-[11px] ${muted}`}>
                          {file.contentPreview}
                        </pre>
                      )}
                    </details>
                  ))}
                </div>

                <div className={`rounded-lg border ${card} p-4 space-y-3`}>
                  <p className="font-mono text-xs">CONFIGURATION BACKUPS ({backups.length})</p>
                  {backups.length === 0 ? (
                    <p className={`text-xs ${muted}`}>No configuration backups created yet.</p>
                  ) : (
                    backups.map((b) => (
                      <div key={b.backupId} className={`flex items-center justify-between border-t ${hairline} pt-2.5 text-xs`}>
                        <div>
                          <p className="font-mono">{b.target}</p>
                          <p className={`font-mono text-[11px] ${muted}`}>
                            Previous: {b.previousValue} · SHA-256: {b.sha256.slice(0, 14)}…
                          </p>
                        </div>
                        <button
                          onClick={() => handleRestoreBackup(b.backupId)}
                          disabled={busyAction === b.backupId}
                          className={`rounded border ${hairline} px-3 py-1 font-mono text-xs`}
                        >
                          Restore
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </div>
            )}
          </section>
        )}

        {tab === 'network' && (
          <section className="space-y-6">
            <div>
              <h2 className="text-lg font-medium">Network Diagnostics Lab</h2>
              <p className={`text-xs mt-0.5 ${muted}`}>
                Measures real DNS resolution, TCP handshake RTT, jitter, packet loss, and radio metrics. Note: VPNs add routing/encryption overhead and do not automatically reduce ping.
              </p>
            </div>

            <div className="flex flex-col sm:flex-row gap-2">
              <input
                value={probeHost}
                onChange={(e) => setProbeHost(e.target.value)}
                placeholder="Host (e.g. 1.1.1.1 or dns.google)"
                className={`rounded border ${hairline} bg-transparent px-3 py-2 font-mono text-xs sm:w-72`}
              />
              <button
                onClick={handleNetworkTest}
                disabled={busyAction === 'network'}
                className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300"
              >
                {busyAction === 'network' ? 'Probing…' : connected ? 'Run Android Socket Probe' : 'Run Browser RTT Probe'}
              </button>
            </div>

            {netProbe && (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
                {[
                  ['DNS Resolution', netProbe.dnsResolvedIps.join(', ') || 'Failed'],
                  ['DNS Latency', netProbe.dnsLatencyMs !== null ? `${netProbe.dnsLatencyMs} ms` : 'N/A'],
                  ['Avg / Min / Max RTT', netProbe.avgRttMs !== null ? `${netProbe.avgRttMs} / ${netProbe.minRttMs} / ${netProbe.maxRttMs} ms` : 'Timeout'],
                  ['Jitter / Packet Loss', `${netProbe.jitterMs ?? 'N/A'} ms · ${netProbe.packetLossPct}% loss`],
                  ['Transport / VPN', `${netProbe.transport}${netProbe.vpnActive ? ' (VPN Active)' : ''}`],
                  ['Wi-Fi Signal (RSSI)', netProbe.wifiRssiDbm !== null ? `${netProbe.wifiRssiDbm} dBm` : netProbe.wifiPermissionMissing ? 'Grant Location Permission' : 'N/A'],
                  ['Wi-Fi Link Speed', netProbe.wifiLinkSpeedMbps !== null ? `${netProbe.wifiLinkSpeedMbps} Mbps` : 'N/A'],
                  ['Wi-Fi Band', netProbe.wifiFrequencyMhz !== null ? `${netProbe.wifiFrequencyMhz} MHz` : 'N/A'],
                ].map(([k, v]) => (
                  <div key={k} className={`rounded-lg border ${card} p-4`}>
                    <p className={`font-mono text-[10px] uppercase ${muted}`}>{k}</p>
                    <p className="mt-2 font-mono text-sm">{v}</p>
                  </div>
                ))}
              </div>
            )}

            {!connected && browserProbe && (
              <div className={`rounded-lg border ${card} p-4 font-mono text-xs space-y-1`}>
                <p>BROWSER FETCH PROBE (LIMITED TO HTTP TIMING):</p>
                <p>Reachable: {browserProbe.reachable ? 'Yes' : 'No'} · Avg: {browserProbe.avgMs ?? 'N/A'} ms · Jitter: {browserProbe.jitterMs ?? 'N/A'} ms · Loss: {browserProbe.lossPct}%</p>
              </div>
            )}
          </section>
        )}

        {tab === 'games' && (
          <section className="space-y-6">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-medium">Game Environment Diagnostics</h2>
                <p className={`text-xs mt-0.5 ${muted}`}>
                  Select an installed Android game to check thermal, memory, and network readiness. Never modifies game files, memory, or anti-cheat.
                </p>
              </div>
              <button
                disabled={!connected || busyAction === 'games'}
                onClick={handleLoadGames}
                className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300 disabled:opacity-40"
              >
                Query Installed Games
              </button>
            </div>

            {games.length > 0 && (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className={`rounded-lg border ${card} p-4 space-y-2`}>
                  <p className={`font-mono text-[10px] uppercase ${muted}`}>Installed Games ({games.length})</p>
                  {games.map((g) => (
                    <button
                      key={g.packageName}
                      onClick={() => setSelectedGame(g)}
                      className={`w-full text-left p-2.5 rounded border text-xs ${
                        selectedGame?.packageName === g.packageName ? 'border-white' : hairline
                      }`}
                    >
                      <p className="font-medium">{g.label}</p>
                      <p className={`font-mono text-[10px] ${muted}`}>
                        {g.packageName} · v{g.versionName} · targetSDK {g.targetSdk}
                      </p>
                    </button>
                  ))}
                </div>

                {selectedGame && telemetry && (
                  <div className={`rounded-lg border ${card} p-4 space-y-3 text-xs`}>
                    <p className="font-mono text-xs uppercase">{selectedGame.label} — Readiness Check</p>
                    <p className="font-mono">Thermal State: {telemetry.thermalStatus} ({telemetry.batteryTempC ?? 'N/A'}°C)</p>
                    <p className="font-mono">Available RAM: {formatBytes(telemetry.ramAvailableBytes)} / {formatBytes(telemetry.ramTotalBytes)}</p>
                    <p className="font-mono">Network: {telemetry.networkTransport} (Validated: {String(telemetry.networkValidated)})</p>
                    <p className={muted}>
                      Compatibility: Package targets SDK {selectedGame.targetSdk} on Android SDK {telemetry.sdkInt} ({telemetry.cpuArchitecture}).
                    </p>
                  </div>
                )}
              </div>
            )}
          </section>
        )}

        {tab === 'access' && (
          <section className="space-y-6">
            <div>
              <h2 className="text-lg font-medium">Advanced Android Access Control</h2>
              <p className={`text-xs mt-0.5 ${muted}`}>Transparent privilege verification across Normal APIs, ADB Bridge, Shizuku, and Root.</p>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {[
                ['Normal Android APIs', access ? (access.normalApiAvailable ? 'ACTIVE' : 'UNAVAILABLE') : 'DISCONNECTED', 'Standard ActivityManager, StatFs, BatteryManager, PowerManager, NetworkCapabilities.'],
                ['ADB Bridge', connected ? 'CONNECTED (127.0.0.1:8765)' : 'NOT CONNECTED', 'Run `adb forward tcp:8765 tcp:8765` over authorized USB or Wireless Debugging.'],
                ['Shizuku Integration', access ? (access.shizukuAuthorized ? 'AUTHORIZED' : access.shizukuBinderAlive ? 'DETECTED (NEEDS APPROVAL)' : 'NOT RUNNING') : 'UNKNOWN', 'Enables non-root privileged inspection, cache trimming, and Private DNS repairs.'],
                ['Root (Magisk / su)', access ? (access.rootVerifiedUid0 ? 'VERIFIED (uid=0)' : access.rootBinaryPresent ? 'SU FOUND (UNVERIFIED)' : 'NOT PRESENT') : 'UNKNOWN', 'Optional full system diagnostics after explicit uid=0 verification.'],
              ].map(([title, status, desc]) => (
                <div key={title} className={`rounded-lg border ${card} p-5 space-y-2`}>
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-medium">{title}</h3>
                    <span className="font-mono text-[10px] border border-neutral-700 px-2 py-0.5 rounded">{status}</span>
                  </div>
                  <p className={`text-xs ${muted}`}>{desc}</p>
                </div>
              ))}
            </div>
          </section>
        )}

        {tab === 'updates' && (
          <section className="space-y-6">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-medium">Update Center</h2>
                <p className={`text-xs mt-0.5 ${muted}`}>Installed Version: v{APP_VERSION} · Verified against GitHub Releases API.</p>
              </div>
              <button
                onClick={handleCheckUpdate}
                disabled={busyAction === 'update'}
                className="rounded bg-white text-black px-4 py-2 text-xs font-medium border border-neutral-300"
              >
                {busyAction === 'update' ? 'Checking…' : 'Check for Updates'}
              </button>
            </div>

            {releaseInfo && (
              <div className={`rounded-lg border ${card} p-5 space-y-3 text-xs`}>
                <div className="flex justify-between font-mono">
                  <span>CURRENT: v{releaseInfo.currentVersion}</span>
                  <span>LATEST: {releaseInfo.latestVersion ? `v${releaseInfo.latestVersion}` : 'N/A'}</span>
                </div>
                {releaseInfo.error ? (
                  <p className="font-mono text-amber-400">Verification Error: {releaseInfo.error}</p>
                ) : (
                  <>
                    <p>{releaseInfo.updateAvailable ? 'A newer verified release is available.' : 'You are running the latest verified build.'}</p>
                    <pre className={`rounded border ${hairline} p-3 font-mono text-[11px] whitespace-pre-wrap ${muted}`}>{releaseInfo.changelog}</pre>
                    {releaseInfo.downloadUrl && releaseInfo.updateAvailable && (
                      <a
                        href={releaseInfo.downloadUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-block rounded bg-white text-black px-4 py-2 font-medium"
                      >
                        Download Verified Release
                      </a>
                    )}
                  </>
                )}
              </div>
            )}
          </section>
        )}
      </main>

      {activeRepairFinding && (
        <RepairWorkflowModal
          finding={activeRepairFinding}
          onExecute={(actionId) => client.executeRepair(actionId)}
          onClose={() => {
            setActiveRepairFinding(null);
            handleRunScan();
          }}
        />
      )}
    </div>
  );
}
