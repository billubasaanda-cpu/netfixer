import React, { useState } from 'react';
import type { DiagnosticFinding, RepairExecutionResult } from '../types/nexus';

interface Props {
  finding: DiagnosticFinding;
  onExecute: (actionId: string) => Promise<RepairExecutionResult>;
  onClose: () => void;
}

const STAGES = ['SCAN', 'DETECT', 'EXPLAIN', 'BACKUP', 'CONFIRM', 'REPAIR', 'VERIFY'] as const;

export const RepairWorkflowModal: React.FC<Props> = ({ finding, onExecute, onClose }) => {
  const [stageIndex, setStageIndex] = useState<number>(4);
  const [confirmed, setConfirmed] = useState(false);
  const [running, setRunning] = useState(false);
  const [result, setResult] = useState<RepairExecutionResult | null>(null);

  const handleRun = async () => {
    if (!finding.repairActionId) return;
    setRunning(true);
    setStageIndex(5);
    try {
      const res = await onExecute(finding.repairActionId);
      setResult(res);
      setStageIndex(6);
    } finally {
      setRunning(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
      <div className="w-full max-w-xl rounded-lg border border-neutral-800 bg-black p-6 text-neutral-100">
        <div className="flex items-center justify-between border-b border-neutral-800 pb-4">
          <div>
            <p className="font-mono text-[11px] uppercase tracking-widest text-neutral-500">Verified Repair Pipeline</p>
            <h2 className="mt-1 text-base font-medium">{finding.title}</h2>
          </div>
          <button onClick={onClose} className="text-xs font-mono text-neutral-400 hover:text-white">
            ESC
          </button>
        </div>

        <div className="my-5 flex flex-wrap gap-1.5">
          {STAGES.map((stage, i) => (
            <span
              key={stage}
              className={`rounded border px-2 py-0.5 font-mono text-[10px] ${
                i < stageIndex
                  ? 'border-neutral-700 bg-neutral-900 text-neutral-300'
                  : i === stageIndex
                  ? 'border-white bg-white text-black font-semibold'
                  : 'border-neutral-800 text-neutral-600'
              }`}
            >
              {stage}
            </span>
          ))}
        </div>

        <div className="space-y-4 text-sm">
          <div>
            <p className="font-mono text-[11px] uppercase text-neutral-500">Diagnostic Evidence</p>
            <pre className="mt-1 overflow-x-auto rounded border border-neutral-800 bg-neutral-950 p-3 font-mono text-xs text-neutral-300">
              {finding.evidence}
            </pre>
          </div>

          <div>
            <p className="font-mono text-[11px] uppercase text-neutral-500">Root Cause &amp; Action</p>
            <p className="mt-1 text-neutral-300">{finding.explanation}</p>
            <p className="mt-1 text-neutral-400">Recommended: {finding.recommendation}</p>
            <p className="mt-1 font-mono text-xs text-neutral-500">Required Privilege: {finding.requiredAccess}</p>
          </div>

          {!result && (
            <label className="flex items-start gap-2.5 rounded border border-neutral-800 bg-neutral-950 p-3 text-xs text-neutral-300">
              <input
                type="checkbox"
                checked={confirmed}
                onChange={(e) => setConfirmed(e.target.checked)}
                className="mt-0.5 accent-white"
              />
              <span>
                I authorize NEXUS OS to create a SHA-256 backup of the current state, apply repair action{' '}
                <code className="font-mono text-white">{finding.repairActionId}</code>, and run post-modification verification.
              </span>
            </label>
          )}

          {result && (
            <div className="rounded border border-neutral-800 bg-neutral-950 p-4 space-y-2">
              <div className="flex items-center justify-between font-mono text-xs">
                <span>VERIFICATION RESULT</span>
                <span className={result.verified ? 'text-emerald-400' : 'text-amber-400'}>
                  {result.verified ? 'VERIFIED' : result.executed ? 'UNVERIFIED' : 'BLOCKED / MANUAL ACTION REQUIRED'}
                </span>
              </div>
              <p className="text-xs text-neutral-300">{result.message}</p>
              <pre className="overflow-x-auto rounded bg-black p-2 font-mono text-[11px] text-neutral-400">
                {result.verificationEvidence}
              </pre>
              {result.backup && (
                <p className="font-mono text-[11px] text-neutral-500">
                  Backup ID: {result.backup.backupId} (SHA-256: {result.backup.sha256.slice(0, 16)}…)
                </p>
              )}
            </div>
          )}
        </div>

        <div className="mt-6 flex justify-end gap-3 border-t border-neutral-800 pt-4">
          <button
            onClick={onClose}
            className="rounded border border-neutral-800 px-4 py-2 text-xs font-medium text-neutral-300 hover:border-neutral-600"
          >
            Close
          </button>
          {!result && (
            <button
              disabled={!confirmed || running}
              onClick={handleRun}
              className="rounded bg-white px-4 py-2 text-xs font-medium text-black disabled:opacity-35"
            >
              {running ? 'Executing & Verifying…' : 'Backup, Repair & Verify'}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
