<template>
  <v-app-bar elevation="1">
    <template #prepend>
      <v-hover v-slot="{ isHovering, props }">
        <v-app-bar-nav-icon
          v-bind="props"
          @click="appStore.drawer = !appStore.drawer"
        >
          <template #default>
            <KTooltip
              activator="parent"
              location="end"
              :text="tooltipMessage"
            />

            <v-badge
              :model-value="unreadCount > 0 && !appStore.drawer"
              dot
              floating
              color="info"
            >
              <v-icon
                :icon="
                  display.mobile.value
                    ? 'i-mdi:menu'
                    : isHovering
                      ? appStore.drawer
                        ? 'i-tabler:layout-sidebar-left-collapse'
                        : 'i-tabler:layout-sidebar-left-expand'
                      : 'i-tabler:layout-sidebar'
                "
              />
            </v-badge>
          </template>
        </v-app-bar-nav-icon>
      </v-hover>
    </template>

    <v-app-bar-title v-if="display.smAndUp.value">
      <RouterLink to="/">
        <v-avatar start>
          <v-img src="@/assets/logo.svg" />
        </v-avatar>
      </RouterLink>
      Komga
    </v-app-bar-title>

    <template #append>
      <div class="d-flex align-center ga-2 pe-2">
        <TaskIndicator v-if="isAdmin" />
        <UserMenu />
      </div>
    </template>
  </v-app-bar>
</template>

<script setup lang="ts">
import { useAppStore } from '@/stores/app'
import { useAnnouncements } from '@/colada/announcements'
import { useIntl } from 'vue-intl'
import { useDisplay } from 'vuetify'
import { useCurrentUser } from '@/colada/users'

const intl = useIntl()
const display = useDisplay()

const appStore = useAppStore()
const { unreadCount } = useAnnouncements()
const { isAdmin } = useCurrentUser()

const expandMessage = intl.formatMessage({
  description: 'Sidebar button: tooltip expand',
  defaultMessage: 'Expand sidebar',
  id: 'RTNaxB',
})
const collapseMessage = intl.formatMessage({
  description: 'Sidebar button: tooltip collapse',
  defaultMessage: 'Collapse sidebar',
  id: '0JF9f5',
})
const tooltipMessage = computed(() =>
  display.mobile.value ? expandMessage : appStore.drawer ? collapseMessage : expandMessage,
)
</script>
