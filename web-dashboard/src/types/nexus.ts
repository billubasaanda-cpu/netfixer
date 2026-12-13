export type AccessLevel = 'NORMAL' | 'ADB' | 'SHIZUKU' | 'ROOT';
export type Severity = 'INFO' | 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type ScanCategory = 'SYSTEM' | 'NETWORK' | 'CUSTOM_ROM' | 'GAMING';

export interface AccessState {
  normalApiAvailable: boolean;
  adbEnabled: boolean;
  shizukuBinderAlive: boolean;
  shizukuAuthorized: boolean;
  rootBinaryPresent: boolean;
  rootVerifiedUid0: boolean;
  effectivePrivilege: AccessLevel;
}

export interface DeviceTelemetry {
  timestampEpochMs: number;
  manufacturer: string;
  model: string;
  androidVersion: string;
  sdkInt: number;
  securityPatch: string;
  romName: string;
  romType: string;
  kernelVersion: string | null;
  cpuArchitecture: string;
  ramAvailableBytes: number;
  ramTotalBytes: number;
  lowMemoryState: boolean;
  storageAvailableBytes: number;
  storageTotalBytes: number;
  batteryLevelPct: number;
  batteryTempC: number | null;
  batteryStatus: string;
  thermalStatus: string;
  networkTransport: string;
  networkValidated: boolean;
  vpnActive: boolean;
}

export interface DiagnosticFinding {
  id: string;
  category: ScanCategory;
  title: string;
  severity: Severity;
  evidence: string;
  explanation: string;
  recommendation: string;
  requiredAccess: AccessLevel;
  repairActionId: string | null;
  settingsIntentAction: string | null;
}

export interface ScanReport {
  scanId: string;
  timestampEpochMs: number;
  durationMs: number;
  findings: DiagnosticFinding[];
}

export interface ConfigAnomaly {
  key: string;
  actualValue: string;
  safeReferenceValue: string;
  sourceFile: string;
  lineNumber: number | null;
  severity: Severity;
  explanation: string;
  canModifyDirectly: boolean;
}

export interface ConfigFileSnapshot {
  path: string;
  readable: boolean;
  lineCount: number;
  contentPreview: string | null;
  errorReason: string | null;
}

export interface CrDroidInspectionReport {
  isCrDroidDetected: boolean;
  crDroidVersion: string | null;
  buildType: string | null;
  accessibleProps: Record<string, string>;
  files: ConfigFileSnapshot[];
  anomalies: ConfigAnomaly[];
}

export interface BackupRecord {
  backupId: string;
  timestampEpochMs: number;
  target: string;
  previousValue: string;
  sha256: string;
}

export interface RepairExecutionResult {
  repairActionId: string;
  executed: boolean;
  backup: BackupRecord | null;
  verified: boolean;
  verificationEvidence: string;
  message: string;
  fallbackSettingsAction: string | null;
}

export interface NetworkProbeResult {
  timestampEpochMs: number;
  targetHost: string;
  dnsResolvedIps: string[];
  dnsLatencyMs: number | null;
  probesSent: number;
  probesSucceeded: number;
  packetLossPct: number;
  avgRttMs: number | null;
  minRttMs: number | null;
  maxRttMs: number | null;
  jitterMs: number | null;
  wifiRssiDbm: number | null;
  wifiLinkSpeedMbps: number | null;
  wifiFrequencyMhz: number | null;
  wifiPermissionMissing: boolean;
  transport: string;
  vpnActive: boolean;
}

export interface InstalledGameInfo {
  packageName: string;
  label: string;
  versionName: string;
  targetSdk: number;
}
