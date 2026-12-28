/**
 * router/index.ts
 *
 * Automatic routes for `./src/pages/*.vue`
 */

import { createRouter, createWebHistory, type RouterOptions } from 'vue-router'
import { setupLayouts } from 'virtual:generated-layouts'
import { routes } from 'vue-router/auto-routes'
import { parse, stringify } from 'qs'

import { scrollerQuery, scrollMap } from '@/router/scroll'
import { decideDynamicImportRecovery } from '@/router/dynamic-import-failure'

const router = createRouter({
  history: createWebHistory(
    import.meta.env.PROD
      ? window.location.pathname.startsWith(`${window.resourceBaseUrl || '/'}next/`) ||
        window.location.pathname === `${window.resourceBaseUrl || '/'}next`
        ? `${window.resourceBaseUrl || '/'}next/`
        : window.resourceBaseUrl
      : import.meta.env.BASE_URL,
  ),
  routes: setupLayouts(routes),
  scrollBehavior(to, from, savedPosition) {
    // ignore redundant navigations (like useRouteQuery syncing URL parameters)
    // this prevents the page from jumping when filters or tabs are clicked
    if (to.path === from.path) {
      return false
    }

    // use savedPosition has an indicator that this is a popstate navigation
    // scroll position is saved in scrollMap
    const scrollTo = savedPosition ? (scrollMap.get(to.path) ?? 0) : 0
    return new Promise((resolve) => {
      void nextTick(() => {
        document.querySelector(scrollerQuery)?.scrollTo(0, scrollTo)
        resolve(false)
      })
    })
  },
  stringifyQuery: stringify,
  parseQuery: ((query: string) => parse(query)) as unknown as NonNullable<
    RouterOptions['parseQuery']
  >,
})

// Workaround for https://github.com/vitejs/vite/issues/11804
router.onError((err, to) => {
  const recovery = decideDynamicImportRecovery({
    error: err,
    online: typeof navigator === 'undefined' ? true : navigator.onLine,
    alreadyRetried: localStorage.getItem('vuetify:dynamic-reload') !== null,
    isErrorRoute: to.path === '/error',
  })
  if (recovery === 'reload') {
    console.log('Reloading page to fix dynamic import error')
    localStorage.setItem('vuetify:dynamic-reload', 'true')
    location.assign(router.resolve(to).href)
  } else if (recovery === 'error-page') {
    // A reload can never succeed while offline; fall back to the precached
    // /error route instead of sitting on a blank view.
    console.error('Dynamic import error while offline, showing the error page instead', err)
    void router.push('/error').catch((pushError: unknown) => console.error(pushError))
  } else if (
    err?.message?.includes?.('Failed to fetch dynamically imported module') &&
    localStorage.getItem('vuetify:dynamic-reload')
  ) {
    console.error('Dynamic import error, reloading page did not fix it', err)
  } else {
    console.error(err)
  }
})

void router.isReady().then(() => {
  localStorage.removeItem('vuetify:dynamic-reload')
})

export default router
