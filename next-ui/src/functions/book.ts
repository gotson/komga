import type {
  BookDto,
  BookMetadataDto,
  BookMetadataUpdateDto,
  SeriesDto,
} from '@/generated/openapi'
import { useQueryCache } from '@pinia/colada'
import { seriesDetailQuery } from '@/colada/series'

export async function getParentSeries(
  book: MaybeRefOrGetter<BookDto>,
): Promise<SeriesDto | undefined> {
  const query = seriesDetailQuery({ seriesId: toValue(book).seriesId })
  const queryCache = useQueryCache()
  const cacheEntry = queryCache.ensure(query)
  try {
    const state = await queryCache.refresh(cacheEntry)
    return state.data
  } catch (ignored) {
    return undefined
  }
}

export function bookMetadataToUpdateDto(metadata: Partial<BookMetadataDto>): BookMetadataUpdateDto {
  return Object.assign({}, metadata, {
    releaseDate: metadata.releaseDate
      ? metadata.releaseDate instanceof Date && Number.isFinite(metadata.releaseDate.getTime())
        ? new Intl.DateTimeFormat('en-CA', {
            year: 'numeric',
            month: '2-digit',
            day: '2-digit',
          }).format(metadata.releaseDate)
        : metadata.releaseDate
      : null,
  })
}
