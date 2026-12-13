export interface ReleaseInfo {
  currentVersion: string;
  latestVersion: string | null;
  updateAvailable: boolean;
  publishedAt: string | null;
  changelog: string;
  downloadUrl: string | null;
  checkedAtIso: string;
  error?: string;
}

export const APP_VERSION = '1.0.0';

/**
 * Queries a real GitHub Releases API endpoint; never emits synthetic update alerts.
 */
export async function checkForVerifiedUpdate(repo = 'nexus-os/nexus-diagnostics'): Promise<ReleaseInfo> {
  const checkedAtIso = new Date().toISOString();
  try {
    const res = await fetch(`https://api.github.com/repos/${repo}/releases/latest`, {
      headers: { Accept: 'application/vnd.github+json' },
    });
    if (res.status === 404) {
      return {
        currentVersion: APP_VERSION,
        latestVersion: APP_VERSION,
        updateAvailable: false,
        publishedAt: null,
        changelog: 'No published remote releases found for the configured repository.',
        downloadUrl: null,
        checkedAtIso,
      };
    }
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    const latest = String(data.tag_name || '').replace(/^v/, '');
    const apkAsset = Array.isArray(data.assets)
      ? data.assets.find((a: { name: string }) => a.name.endsWith('.apk'))
      : null;

    return {
      currentVersion: APP_VERSION,
      latestVersion: latest || null,
      updateAvailable: Boolean(latest && latest !== APP_VERSION),
      publishedAt: data.published_at || null,
      changelog: data.body || 'No release notes provided.',
      downloadUrl: apkAsset?.browser_download_url || data.html_url || null,
      checkedAtIso,
    };
  } catch (err) {
    return {
      currentVersion: APP_VERSION,
      latestVersion: null,
      updateAvailable: false,
      publishedAt: null,
      changelog: '',
      downloadUrl: null,
      checkedAtIso,
      error: err instanceof Error ? err.message : 'Unable to reach release server',
    };
  }
}
