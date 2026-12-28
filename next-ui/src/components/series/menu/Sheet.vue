<template>
  <ItemMenuSheet
    v-model="isShown"
    :actions="actionsDefault"
    :manage-actions="actionsManagement"
    :activator="activator"
    :sheet-title="series.metadata.title"
    :sheet-subtitle="
      $formatMessage({
        description: 'Series bottom sheet, subtitle',
        defaultMessage: 'Series',
        id: 'Gwmnm6',
      })
    "
  />
</template>

<script setup lang="ts">
import { useSeriesActions } from '@/composables/series/useSeriesActions'
import { createOrderCompareFn } from '@/functions/sort'
import { ActionName } from '@/types/action/action'
import { useSelectionStore } from '@/stores/selection'
import { useSelectAction } from '@/composables/selection'
import { usePrimaryInput } from '@/composables/device'
import type { SeriesDto } from '@/generated/openapi'

const isShown = defineModel<boolean>({ default: false })

const {
  activator,
  series,
  excludeActions = [],
  addSelectAction = false,
} = defineProps<{
  activator: string | Element
  series: SeriesDto
  excludeActions?: ActionName[]
  addSelectAction?: boolean
}>()

const main = [
  ActionName.OpenReader,
  ActionName.OpenReaderIncognito,
  ActionName.SaveOffline,
  ActionName.RetryDownload,
  ActionName.RemoveDownload,
  ActionName.ManageDownloads,
  ActionName.MarkRead,
  ActionName.MarkUnread,
  ActionName.AddToCollection,
  ActionName.RemoveFromCollection,
  ActionName.AddToReadList,
  ActionName.Download,
] as ActionName[]
const management = [
  ActionName.EditEntity,
  ActionName.RefreshMetadata,
  ActionName.Analyze,
  ActionName.Delete,
] as ActionName[]

function afterClick() {
  isShown.value = false
}

const selectionStore = useSelectionStore()
const { isTouchPrimary } = usePrimaryInput()
const { selectAction } = useSelectAction(() => series, afterClick)

const { actions } = useSeriesActions(() => series, afterClick)
const actionsDefault = computed(() => [
  ...(addSelectAction && selectionStore.isEmpty && isTouchPrimary.value
    ? [selectAction.value]
    : []),
  ...actions.value
    .filter((it) => main.includes(it.action) && !excludeActions.includes(it.action))
    .toSorted(createOrderCompareFn(main, (it) => it.action.toString())),
])
const actionsManagement = computed(() =>
  actions.value
    .filter((it) => management.includes(it.action) && !excludeActions.includes(it.action))
    .toSorted(createOrderCompareFn(management, (it) => it.action.toString())),
)
</script>
