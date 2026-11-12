const APP_EXECUTABLE_ID = /^\{[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\}\\[a-z0-9][a-z0-9._-]{0,127}\.exe$/i
const APP_PACKAGE_ID = /^[a-z0-9._!+-]{1,260}$/i

/** Convert only the two identifier formats returned by Get-StartApps to a shell AppsFolder target. */
export function startMenuAppFolderTarget(appId: string): string | null {
  if (APP_PACKAGE_ID.test(appId) || APP_EXECUTABLE_ID.test(appId)) {
    return `shell:AppsFolder\\${appId}`
  }
  return null
}
