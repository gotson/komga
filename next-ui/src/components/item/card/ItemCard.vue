<template>
  <v-card
    v-on-long-press.prevent="onCardLongPress"
    :width="width"
    :link="!!cardTo"
    @click="onCardClick"
  >
    <v-hover
      v-slot="{ props }"
      v-model="isHovering"
      :disabled="overlayDisabled"
    >
      <div
        :class="['position-relative', { 'cursor-pointer': isPreSelect || selected }]"
        v-bind="props"
        @click="(event: Event) => (isPreSelect || selected ? onOverlayClick(event) : {})"
      >
        <v-img
          :cover="stretchPoster"
          :position="stretchPoster ? 'top ' : undefined"
          :src="posterUrl"
          lazy-src="@/assets/cover.svg"
          aspect-ratio="0.7071"
          :class="{ normal: true, inset: selected }"
        >
          <template #placeholder>
            <div class="d-flex align-center justify-center fill-height">
              <v-progress-circular
                color="grey"
                indeterminate
              />
            </div>
          </template>

          <!--  This will just show lazy-src without the v-progress  -->
          <template #error></template>

          <!-- Download availability and reading status are independent. -->
          <div
            v-if="downloadStatus || topRightIcon || topRight"
            class="top-0 right-0 position-absolute d-flex align-center ga-2 translucent text-white px-2 py-1 font-weight-bold text-body-small"
            style="border-bottom-left-radius: 4px"
          >
            <span
              v-if="downloadStatus"
              role="img"
              :aria-label="downloadLabel"
              :title="downloadLabel"
              class="d-inline-flex"
            >
              <v-icon
                :icon="
                  downloadStatus === 'update-available'
                    ? 'i-mdi:cloud-alert'
                    : 'i-mdi:cloud-download'
                "
              />
            </span>
            <span
              v-if="topRightIcon"
              :role="topRightIcon === 'i-mdi:check' ? 'img' : undefined"
              :aria-label="topRightIcon === 'i-mdi:check' ? readLabel : undefined"
              :title="topRightIcon === 'i-mdi:check' ? readLabel : undefined"
              class="d-inline-flex"
            >
              <v-icon :icon="topRightIcon" />
            </span>
            <template v-else>{{ topRight }}</template>
          </div>

          <!--  Progress bar  -->
          <v-progress-linear
            v-if="progressPercent"
            :model-value="progressPercent"
            color="primary"
            height="10"
            :rounded="false"
            :stop-indicator="false"
            class="position-absolute bottom-0"
            style="top: unset"
          />
        </v-img>

        <!--  The overlay is outside the image, so that we can scale transform the image only -->
        <v-overlay
          :model-value="overlayShown"
          :opacity="overlayTransparent ? 0 : 0.3"
          contained
          transition="fade-transition"
          content-class="fill-height w-100"
        >
          <!--  Top left selection  -->
          <v-btn
            v-if="!hideSelection"
            icon
            :variant="selected || preSelect ? 'text' : 'plain'"
            class="top-0 left-0 position-absolute"
            @click.stop="(event: Event) => emit('selection', !selected, event)"
          >
            <template v-if="selected">
              <!--  The plain circle is under the icon, so that there is white background in the check -->
              <v-icon
                color="white"
                icon="i-mdi:circle"
                class="position-absolute"
              />
              <v-icon
                color="primary"
                icon="i-mdi:checkbox-marked-circle"
                class="position-relative"
              />
            </template>

            <v-icon
              v-if="!selected"
              color="white"
              :icon="
                isPreSelect && isHovering && !isTouchPrimary
                  ? 'i-mdi:checkbox-marked-circle'
                  : 'i-mdi:checkbox-blank-circle-outline'
              "
            />
          </v-btn>

          <!--  Center FAB  -->
          <v-hover
            v-if="isHovering && fabIcon && !hideFab"
            v-slot="{ isHovering: fabHover, props: fabProps }"
          >
            <v-fab
              :icon="fabIcon"
              location="center center"
              absolute
              :variant="fabHover ? 'flat' : 'outlined'"
              :color="fabHover ? 'primary' : 'white'"
              :class="{ plain: !fabHover }"
              v-bind="fabProps"
              @click.stop="emit('clickFab')"
            />
          </v-hover>

          <!--  Bottom left quick action icon  -->
          <v-icon-btn
            v-if="isHovering && quickActionIcon && !hideQuickAction"
            v-bind="quickActionPropsOverlay"
            :icon="quickActionIcon"
            variant="plain"
            color="white"
            class="bottom-0 left-0 position-absolute"
            @click.stop="emit('clickQuickAction')"
          />

          <!--  Bottom right menu icon  -->
          <v-icon-btn
            v-if="isHovering && menuIcon && !hideMenu"
            :icon="menuIcon"
            variant="plain"
            color="white"
            class="bottom-0 right-0 position-absolute"
            v-bind="menuProps"
            @click.stop="emit('clickMenu')"
          />
        </v-overlay>

        <!--  Underlay: Bottom left quick action icon  -->
        <!--  Underlay is necessary to use as activator for dialogs, as the overlay disappears when it loses focus  -->
        <v-icon-btn
          v-bind="quickActionPropsUnderlay"
          variant="text"
          color="red"
          class="bottom-0 left-0 position-absolute"
          style="z-index: -50"
        />
      </div>
    </v-hover>

    <v-card-title
      :class="['text-label-large px-2 pb-0 mb-2', { 'force-line-count text-wrap': title.lines }]"
      :style="[{ '--lines': title.lines }, { '--line-height': 1.6 }]"
    >
      <RouterLink
        v-if="title.routerLink"
        :to="title.routerLink"
        class="link-underline"
        @click.stop
        >{{ title.text }}</RouterLink
      >
      <span v-else>{{ title.text }}</span>
    </v-card-title>

    <template
      v-for="(line, i) in lines"
      :key="i"
    >
      <v-card-subtitle
        v-if="line.text || line.allowEmpty"
        :class="[
          'px-2 mb-1',
          { 'min-height': line.allowEmpty },
          line.classes,
          { 'force-line-count text-wrap': line.lines && line.lines > 1 ? line.lines : undefined },
        ]"
        :style="[{ '--lines': line.lines }, { '--line-height': 1.4 }]"
      >
        <RouterLink
          v-if="line.routerLink"
          :to="line.routerLink"
          class="link-underline"
          @click.stop
          >{{ line.text }}</RouterLink
        >
        <span v-else>{{ line.text }}</span>
      </v-card-subtitle>
    </template>
  </v-card>
</template>

<script setup lang="ts">
import type { ItemCardEmits, ItemCardLine, ItemCardProps, ItemCardTitle } from '@/types/ItemCard'
import { vOnLongPress } from '@vueuse/components'
import { usePrimaryInput } from '@/composables/device'
import { reactiveOmit, reactivePick } from '@vueuse/core'
import type { RouteLocationObject } from '@/types/route'
import { useIntl } from 'vue-intl'
import { swallowNextContextMenu } from '@/functions/touch'

const { isTouchPrimary } = usePrimaryInput()
const router = useRouter()
const intl = useIntl()

const {
  stretchPoster,
  width = 150,
  disableSelection = false,
  selected = false,
  preSelect = false,
  fabIcon,
  quickActionIcon,
  quickActionProps = {},
  menuIcon,
  cardTo,
  downloadStatus,
} = defineProps<
  ItemCardProps & {
    /**
     * Poster URL.
     */
    posterUrl?: string
    /**
     * Card title. Displayed under the poster.
     */
    title: ItemCardTitle
    /**
     * Lines of text to display under the title.
     */
    lines?: ItemCardLine[]
    /**
     * Number displayed in the top-right corner.
     */
    topRight?: number
    /**
     * Icon displayed in the top-right corner. Takes precedence over `topRight`.
     */
    topRightIcon?: string
    /**
     * Download badge displayed alongside the reading status.
     */
    downloadStatus?: 'downloaded' | 'update-available'
    /**
     * Icon displayed in the middle.
     */
    fabIcon?: string
    /**
     * Icon displayed in the bottom-left corner.
     */
    quickActionIcon?: string
    /**
     * Props to pass to the menu icon element.
     */
    quickActionProps?: Record<string, unknown>
    /**
     * Icon displayed in the bottom-right corner.
     */
    menuIcon?: string
    /**
     * Props to pass to the menu icon element.
     */
    menuProps?: object
    progressPercent?: number
    cardTo?: RouteLocationObject
  }
>()

const emit = defineEmits<
  ItemCardEmits & {
    clickFab: []
    clickQuickAction: []
    clickMenu: []
    cardLongPress: []
  }
>()

const downloadLabel = computed(() =>
  downloadStatus === 'update-available'
    ? intl.formatMessage({
        description: 'Card badge: a saved download has a newer version on the server',
        defaultMessage: 'Downloaded; update available',
        id: '+ir2Ig',
      })
    : intl.formatMessage({
        description: 'Card badge: content is saved for offline reading',
        defaultMessage: 'Available offline',
        id: 'vRnsnq',
      }),
)
const readLabel = computed(() =>
  intl.formatMessage({
    description: 'Card badge: book or series has been read',
    defaultMessage: 'Read',
    id: 'ZPpUnl',
  }),
)

const isHovering = ref(false)

const overlayDisabled = computed(() => {
  return disableSelection && !fabIcon && !quickActionIcon && !menuIcon
})

const isPreSelect = computed(() => preSelect && !selected && !disableSelection)
const overlayTransparent = computed(
  () => isTouchPrimary.value || ((selected || isPreSelect.value) && !isHovering.value),
)
const overlayShown = computed(() => isHovering.value || isPreSelect.value || selected)
const hideSelection = computed(
  () => disableSelection || (isTouchPrimary.value && !isPreSelect.value && !selected),
)
const hideFab = computed(() => selected || isPreSelect.value || isTouchPrimary.value)
const hideQuickAction = computed(() => selected || isPreSelect.value || isTouchPrimary.value)
const hideMenu = computed(() => selected || isPreSelect.value || isTouchPrimary.value)

// for the quick action button to work as a dialog activator
// when the dialog is shown, the overlay disappears, along with the activator
// we use an underlay with the same positioning, but a negative z-index, and we map the `id` to the underlay
const quickActionPropsOverlay = reactiveOmit(reactive(quickActionProps), 'id')
const quickActionPropsUnderlay = reactivePick(reactive(quickActionProps), 'id')
function onOverlayClick(event: Event) {
  emit('selection', !selected, event)
  event.stopPropagation()
}

function onCardClick(event: Event) {
  if (isPreSelect.value || selected) emit('selection', !selected, event)
  else if (cardTo) void router.push(cardTo)
}

function onCardLongPress() {
  if (isTouchPrimary.value && !isPreSelect.value) {
    swallowNextContextMenu()
    emit('cardLongPress')
  }
}
</script>

<style lang="scss">
.min-height {
  min-height: 1.5rem;
}

.translucent {
  background-color: rgba(0, 0, 0, 0.7);
}

// Required so that opacity change in VOverlay has transition
.v-overlay__scrim {
  transition: opacity 0.3s ease;
}

// Required as initial state so that transition happens on deselect
.normal {
  transform: scale(1);
  transition: transform 0.135s cubic-bezier(0, 0, 0.2, 1);
}
.inset {
  transform: scale(0.78);
  border-radius: 8px;
}

.plain {
  opacity: 0.62;
}
</style>
