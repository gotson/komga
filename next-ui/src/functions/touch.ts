/**
 * Intercepts and cancels the next browser `contextmenu` event at the `window` capture phase
 * (above `document`) so Vuetify's `v-click-outside` directive never receives it and doesn't
 * immediately close an overlay/bottom-sheet opened by a long-press on Chromium.
 */
export function swallowNextContextMenu(): void {
  const stop = (e: MouseEvent) => {
    e.preventDefault()
    e.stopImmediatePropagation()
  }

  // `window` capture is the only phase that executes before `document` capture
  window.addEventListener('contextmenu', stop, { capture: true, once: true })

  // Clean up if the user lifts their finger before Chrome's ~650ms contextmenu threshold
  window.setTimeout(() => {
    window.removeEventListener('contextmenu', stop, { capture: true })
  }, 1500)
}
