package org.gotson.komga.infrastructure.jooq.main

import org.gotson.komga.domain.model.Dimension
import org.gotson.komga.domain.model.ThumbnailSeries
import org.gotson.komga.domain.persistence.ThumbnailSeriesRepository
import org.gotson.komga.infrastructure.jooq.SplitDslDaoBase
import org.gotson.komga.infrastructure.jooq.TempTable.Companion.useTempTable
import org.gotson.komga.jooq.main.Tables
import org.gotson.komga.jooq.main.tables.records.ThumbnailSeriesRecord
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.net.URL

@Component
class ThumbnailSeriesDao(
  dslRW: DSLContext,
  @Qualifier("dslContextRO") dslRO: DSLContext,
  @param:Value("#{@komgaProperties.database.batchChunkSize}") private val batchSize: Int,
) : SplitDslDaoBase(dslRW, dslRO),
  ThumbnailSeriesRepository {
  private val ts = Tables.THUMBNAIL_SERIES
  private val s = Tables.SERIES

  override fun findByIdOrNull(thumbnailId: String): ThumbnailSeries? =
    dslRO
      .selectFrom(ts)
      .where(ts.ID.eq(thumbnailId))
      .fetchOneInto(ts)
      ?.toDomain()

  override fun findAllBySeriesId(seriesId: String): Collection<ThumbnailSeries> =
    dslRO
      .selectFrom(ts)
      .where(ts.SERIES_ID.eq(seriesId))
      .fetchInto(ts)
      .map { it.toDomain() }

  override fun findAllBySeriesIdIdAndType(
    seriesId: String,
    type: ThumbnailSeries.Type,
  ): Collection<ThumbnailSeries> =
    dslRO
      .selectFrom(ts)
      .where(ts.SERIES_ID.eq(seriesId))
      .and(ts.TYPE.eq(type.toString()))
      .fetchInto(ts)
      .map { it.toDomain() }

  override fun getLibraryIdOrNull(thumbnailId: String): String? =
    dslRO
      .select(s.LIBRARY_ID)
      .from(ts)
      .leftJoin(s)
      .on(ts.SERIES_ID.eq(s.ID))
      .where(ts.ID.eq(thumbnailId))
      .fetchOne(s.LIBRARY_ID)

  override fun getSeriesIdOrNull(thumbnailId: String): String? =
    dslRO
      .select(ts.SERIES_ID)
      .from(ts)
      .where(ts.ID.eq(thumbnailId))
      .fetchOne(ts.SERIES_ID)

  // not the image: findSelectedBySeriesIdOrNull would also load it, which a 304 answer is meant to skip
  override fun findSelectedIdAndUrlBySeriesIdOrNull(seriesId: String): Pair<String, URL?>? =
    dslRO
      .select(ts.ID, ts.URL)
      .from(ts)
      .where(ts.SERIES_ID.eq(seriesId))
      .and(ts.SELECTED.isTrue)
      .limit(1)
      .fetchOne()
      ?.let { it.value1() to it.value2()?.let { url -> URL(url) } }

  override fun findSelectedBySeriesIdOrNull(seriesId: String): ThumbnailSeries? =
    dslRO
      .selectFrom(ts)
      .where(ts.SERIES_ID.eq(seriesId))
      .and(ts.SELECTED.isTrue)
      .limit(1)
      .fetchInto(ts)
      .map { it.toDomain() }
      .firstOrNull()

  override fun insert(thumbnail: ThumbnailSeries) {
    dslRW
      .insertInto(ts)
      .set(ts.ID, thumbnail.id)
      .set(ts.SERIES_ID, thumbnail.seriesId)
      .set(ts.URL, thumbnail.url?.toString())
      .set(ts.THUMBNAIL, thumbnail.thumbnail)
      .set(ts.TYPE, thumbnail.type.toString())
      .set(ts.MEDIA_TYPE, thumbnail.mediaType)
      .set(ts.WIDTH, thumbnail.dimension.width)
      .set(ts.HEIGHT, thumbnail.dimension.height)
      .set(ts.FILE_SIZE, thumbnail.fileSize)
      .set(ts.SELECTED, thumbnail.selected)
      .execute()
  }

  override fun update(thumbnail: ThumbnailSeries) {
    dslRW
      .update(ts)
      .set(ts.SERIES_ID, thumbnail.seriesId)
      .set(ts.THUMBNAIL, thumbnail.thumbnail)
      .set(ts.URL, thumbnail.url?.toString())
      .set(ts.SELECTED, thumbnail.selected)
      .set(ts.TYPE, thumbnail.type.toString())
      .set(ts.MEDIA_TYPE, thumbnail.mediaType)
      .set(ts.WIDTH, thumbnail.dimension.width)
      .set(ts.HEIGHT, thumbnail.dimension.height)
      .set(ts.FILE_SIZE, thumbnail.fileSize)
      .where(ts.ID.eq(thumbnail.id))
      .execute()
  }

  @Transactional
  override fun markSelected(thumbnail: ThumbnailSeries) {
    dslRW
      .update(ts)
      .set(ts.SELECTED, false)
      .where(ts.SERIES_ID.eq(thumbnail.seriesId))
      .and(ts.ID.ne(thumbnail.id))
      .execute()

    dslRW
      .update(ts)
      .set(ts.SELECTED, true)
      .where(ts.SERIES_ID.eq(thumbnail.seriesId))
      .and(ts.ID.eq(thumbnail.id))
      .execute()
  }

  override fun delete(thumbnailSeriesId: String) {
    dslRW.deleteFrom(ts).where(ts.ID.eq(thumbnailSeriesId)).execute()
  }

  override fun deleteBySeriesId(seriesId: String) {
    dslRW.deleteFrom(ts).where(ts.SERIES_ID.eq(seriesId)).execute()
  }

  @Transactional
  override fun deleteBySeriesIds(seriesIds: Collection<String>) {
    dslRW.useTempTable(batchSize, seriesIds) { dsl, tempTable ->
      dsl.deleteFrom(ts).where(ts.SERIES_ID.`in`(tempTable.selectTempStrings())).execute()
    }
  }

  private fun ThumbnailSeriesRecord.toDomain() =
    ThumbnailSeries(
      thumbnail = thumbnail,
      url = url?.let { URL(it) },
      selected = selected,
      type = ThumbnailSeries.Type.valueOf(type),
      mediaType = mediaType,
      fileSize = fileSize,
      dimension = Dimension(width, height),
      id = id,
      seriesId = seriesId,
      createdDate = createdDate,
      lastModifiedDate = lastModifiedDate,
    )
}
