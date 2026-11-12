export type DesktopWindowRecord = {
  title: string
  processName: string
  processId: number
  windowHandle: number
}

/**
 * UWP apps can expose the same top-level window through both their app process
 * and ApplicationFrameHost. Prefer the app-owned window in that one duplicate
 * case; preserve every other same-title match so Aura still asks when a choice
 * would otherwise be ambiguous.
 */
export function removeApplicationFrameHostDuplicates(windows: DesktopWindowRecord[]): DesktopWindowRecord[] {
  const byTitle = new Map<string, DesktopWindowRecord[]>()
  for (const window of windows) {
    const title = window.title.toLocaleLowerCase()
    const group = byTitle.get(title) ?? []
    group.push(window)
    byTitle.set(title, group)
  }

  return [...byTitle.values()].flatMap((group) => {
    if (group.length < 2) return group
    const applicationWindows = group.filter((window) => window.processName.toLocaleLowerCase() !== 'applicationframehost')
    return applicationWindows.length === 1 ? applicationWindows : group
  })
}
