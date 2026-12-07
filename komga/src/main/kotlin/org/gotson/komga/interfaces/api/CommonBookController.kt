package org.gotson.komga.interfaces.api

import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import jakarta.servlet.http.HttpServletRequest
import org.apache.commons.io.FilenameUtils
import org.gotson.komga.domain.model.Book
import org.gotson.komga.domain.model.BookWithMedia
import org.gotson.komga.domain.model.EntryNotFoundException
import org.gotson.komga.domain.model.ImageConversionException
import org.gotson.komga.domain.model.Media
import org.gotson.komga.domain.model.MediaNotReadyException
import org.gotson.komga.domain.model.MediaProfile
import org.gotson.komga.domain.model.MediaUnsupportedException
import org.gotson.komga.domain.model.R2Progression
import org.gotson.komga.domain.model.toR2Progression
import org.gotson.komga.domain.persistence.BookRepository
import org.gotson.komga.domain.persistence.MediaRepository
import org.gotson.komga.domain.persistence.ReadProgressRepository
import org.gotson.komga.domain.persistence.SeriesMetadataRepository
import org.gotson.komga.domain.service.BookAnalyzer
import org.gotson.komga.domain.service.BookLifecycle
import org.gotson.komga.infrastructure.image.ImageType
import org.gotson.komga.infrastructure.mediacontainer.ContentDetector
import org.gotson.komga.infrastructure.openapi.OpenApiConfiguration
import org.gotson.komga.infrastructure.security.KomgaPrincipal
import org.gotson.komga.infrastructure.web.getMediaTypeOrDefault
import org.gotson.komga.interfaces.api.dto.MEDIATYPE_PROGRESSION_JSON_VALUE
import org.gotson.komga.interfaces.api.persistence.BookDtoRepository
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.util.MimeTypeUtils
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.server.ResponseStatusException
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.nio.file.NoSuchFileException
import kotlin.io.path.name

private val logger = KotlinLogging.logger {}
private val FONT_EXTENSIONS = listOf("otf", "woff", "woff2", "eot", "ttf", "svg")

@RestController
@RequestMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
class CommonBookController(
  private val mediaRepository: MediaRepository,
  private val bookRepository: BookRepository,
  private val bookDtoRepository: BookDtoRepository,
  private val seriesMetadataRepository: SeriesMetadataRepository,
  private val bookLifecycle: BookLifecycle,
  private val bookAnalyzer: BookAnalyzer,
  private val contentRestrictionChecker: ContentRestrictionChecker,
  private val contentDetector: ContentDetector,
  private val readProgressRepository: ReadProgressRepository,
) {
  fun getWebPubManifestInternal(
    principal: KomgaPrincipal,
    bookId: String,
    webPubGenerator: WebPubGenerator,
  ) = mediaRepository.findByIdOrNull(bookId)?.let { media ->
    when (
      org.gotson.komga.domain.model.MediaType
        .fromMediaType(media.mediaType)
        ?.profile
    ) {
      MediaProfile.DIVINA -> getWebPubManifestDivinaInternal(principal, bookId, webPubGenerator)
      MediaProfile.PDF -> getWebPubManifestPdfInternal(principal, bookId, webPubGenerator)
      MediaProfile.EPUB -> getWebPubManifestEpubInternal(principal, bookId, webPubGenerator)
      null -> throw ResponseStatusException(HttpStatus.NOT_FOUND, "Book analysis failed")
    }
  } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  fun getWebPubManifestEpubInternal(
    principal: KomgaPrincipal,
    bookId: String,
    webPubGenerator: WebPubGenerator,
  ) = bookDtoRepository.findByIdOrNull(bookId, principal.user.id)?.let { bookDto ->
    if (bookDto.media.mediaProfile != MediaProfile.EPUB.name) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Book media type '${bookDto.media.mediaType}' not compatible with requested profile")
    contentRestrictionChecker.checkContentRestrictionBook(principal.user, bookDto)
    webPubGenerator.toManifestEpub(
      bookDto,
      mediaRepository.findById(bookId),
      seriesMetadataRepository.findById(bookDto.seriesId),
    )
  } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  fun getWebPubManifestPdfInternal(
    principal: KomgaPrincipal,
    bookId: String,
    webPubGenerator: WebPubGenerator,
  ) = bookDtoRepository.findByIdOrNull(bookId, principal.user.id)?.let { bookDto ->
    if (bookDto.media.mediaProfile != MediaProfile.PDF.name) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Book media type '${bookDto.media.mediaType}' not compatible with requested profile")
    contentRestrictionChecker.checkContentRestrictionBook(principal.user, bookDto)
    webPubGenerator.toManifestPdf(
      bookDto,
      mediaRepository.findById(bookDto.id),
      seriesMetadataRepository.findById(bookDto.seriesId),
    )
  } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  fun getWebPubManifestDivinaInternal(
    principal: KomgaPrincipal,
    bookId: String,
    webPubGenerator: WebPubGenerator,
  ) = bookDtoRepository.findByIdOrNull(bookId, principal.user.id)?.let { bookDto ->
    contentRestrictionChecker.checkContentRestrictionBook(principal.user, bookDto)
    webPubGenerator.toManifestDivina(
      bookDto,
      mediaRepository.findById(bookDto.id),
      seriesMetadataRepository.findById(bookDto.seriesId),
    )
  } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  fun getBookPageInternal(
    bookId: String,
    pageNumber: Int,
    convertTo: String?,
    request: ServletWebRequest,
    principal: KomgaPrincipal,
    acceptHeaders: MutableList<MediaType>?,
  ): ResponseEntity<ByteArray> =
    bookRepository.findByIdOrNull((bookId))?.let { book ->
      val media = mediaRepository.findById(bookId)
      if (request.checkNotModified(getBookLastModified(media))) {
        return@let ResponseEntity
          .status(HttpStatus.NOT_MODIFIED)
          .setNotModified(media)
          .body(ByteArray(0))
      }

      contentRestrictionChecker.checkContentRestrictionBook(principal.user, book)

      if (media.profile == MediaProfile.PDF && acceptHeaders != null && acceptHeaders.any { it.isCompatibleWith(MediaType.APPLICATION_PDF) }) {
        // keep only pdf and image
        acceptHeaders.removeIf { !it.isCompatibleWith(MediaType.APPLICATION_PDF) && !it.isCompatibleWith(MediaType("image")) }
        MimeTypeUtils.sortBySpecificity(acceptHeaders)
        if (acceptHeaders.first().isCompatibleWith(MediaType.APPLICATION_PDF))
          return getBookPageRawInternal(book, media, pageNumber)
      }

      try {
        val convertFormat =
          when (convertTo?.lowercase()) {
            "jpeg" -> ImageType.JPEG
            "png" -> ImageType.PNG
            "", null -> null
            else -> throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid conversion format: $convertTo")
          }

        val pageContent = bookLifecycle.getBookPage(book, pageNumber, convertFormat)

        ResponseEntity
          .ok()
          .headers(
            HttpHeaders().apply {
              val extension = contentDetector.mediaTypeToExtension(pageContent.mediaType) ?: "jpeg"
              val imageFileName = "${book.name}-$pageNumber$extension"
              contentDisposition =
                ContentDisposition
                  .builder("inline")
                  .filename(imageFileName, StandardCharsets.UTF_8)
                  .build()
              set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
            },
          ).contentType(getMediaTypeOrDefault(pageContent.mediaType))
          .setNotModified(media)
          .body(pageContent.bytes)
      } catch (_: IndexOutOfBoundsException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Page number does not exist")
      } catch (ex: ImageConversionException) {
        throw ResponseStatusException(HttpStatus.NOT_FOUND, ex.message)
      } catch (_: MediaNotReadyException) {
        throw ResponseStatusException(HttpStatus.NOT_FOUND, "Book analysis failed")
      } catch (ex: NoSuchFileException) {
        logger.warn(ex) { "File not found: $book" }
        throw ResponseStatusException(HttpStatus.NOT_FOUND, "File not found, it may have moved")
      }
    } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  @Operation(summary = "Get raw book page", description = "Returns the book page in raw format, without content negotiation.", tags = [OpenApiConfiguration.TagNames.BOOK_PAGES])
  @GetMapping(
    value = [
      "api/v1/books/{bookId}/pages/{pageNumber}/raw",
      "opds/v2/books/{bookId}/pages/{pageNumber}/raw",
    ],
    produces = [MediaType.ALL_VALUE],
  )
  @PreAuthorize("hasRole('PAGE_STREAMING')")
  fun getBookPageRawByNumber(
    @AuthenticationPrincipal principal: KomgaPrincipal,
    request: ServletWebRequest,
    @PathVariable bookId: String,
    @PathVariable pageNumber: Int,
  ): ResponseEntity<ByteArray> =
    bookRepository.findByIdOrNull((bookId))?.let { book ->
      val media = mediaRepository.findById(bookId)
      if (request.checkNotModified(getBookLastModified(media))) {
        return@let ResponseEntity
          .status(HttpStatus.NOT_MODIFIED)
          .setNotModified(media)
          .body(ByteArray(0))
      }

      contentRestrictionChecker.checkContentRestrictionBook(principal.user, book)

      getBookPageRawInternal(book, media, pageNumber)
    } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  fun getBookPageRawInternal(
    book: Book,
    media: Media,
    pageNumber: Int,
  ): ResponseEntity<ByteArray> =
    try {
      val pageContent = bookAnalyzer.getPageContentRaw(BookWithMedia(book, media), pageNumber)

      ResponseEntity
        .ok()
        .headers(
          HttpHeaders().apply {
            val extension = contentDetector.mediaTypeToExtension(pageContent.mediaType) ?: ""
            val pageFileName = "${book.name}-$pageNumber$extension"
            contentDisposition =
              ContentDisposition
                .builder("inline")
                .filename(pageFileName, StandardCharsets.UTF_8)
                .build()
            set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
          },
        ).contentType(getMediaTypeOrDefault(pageContent.mediaType))
        .setNotModified(media)
        .body(pageContent.bytes)
    } catch (_: IndexOutOfBoundsException) {
      throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Page number does not exist")
    } catch (ex: MediaUnsupportedException) {
      throw ResponseStatusException(HttpStatus.BAD_REQUEST, ex.message)
    } catch (_: MediaNotReadyException) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Book analysis failed")
    } catch (ex: NoSuchFileException) {
      logger.warn(ex) { "File not found: $book" }
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "File not found, it may have moved")
    }

  @Operation(summary = "Get Epub resource", description = "Return a resource from within an Epub book.", tags = [OpenApiConfiguration.TagNames.BOOK_WEBPUB])
  @SecurityRequirements
  @GetMapping(
    value = [
      "api/v1/books/{bookId}/resource/{*resource}",
      "opds/v2/books/{bookId}/resource/{*resource}",
    ],
    produces = ["*/*"],
  )
  fun getBookEpubResource(
    request: HttpServletRequest,
    @AuthenticationPrincipal principal: KomgaPrincipal?,
    @PathVariable bookId: String,
    @PathVariable resource: String,
  ): ResponseEntity<ByteArray> {
    val resourceName = resource.removePrefix("/")
    val isFont = FONT_EXTENSIONS.contains(FilenameUtils.getExtension(resourceName).lowercase())

    if (!isFont && principal == null) throw ResponseStatusException(HttpStatus.UNAUTHORIZED)

    val book = bookRepository.findByIdOrNull(bookId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    val media = mediaRepository.findById(book.id)

    if (ServletWebRequest(request).checkNotModified(getBookLastModified(media))) {
      return ResponseEntity
        .status(HttpStatus.NOT_MODIFIED)
        .header("Content-Security-Policy", "script-src 'none'; object-src 'none';")
        .setNotModified(media)
        .body(ByteArray(0))
    }

    if (media.profile != MediaProfile.EPUB) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Book media type '${media.mediaType}' not compatible with requested profile")
    if (!isFont) contentRestrictionChecker.checkContentRestrictionBook(principal!!.user, book)

    val res = media.files.firstOrNull { it.fileName == resourceName } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    val bytes =
      try {
        bookAnalyzer.getFileContent(BookWithMedia(book, media), resourceName)
      } catch (_: EntryNotFoundException) {
        throw ResponseStatusException(HttpStatus.NOT_FOUND)
      }

    return ResponseEntity
      .ok()
      .headers(
        HttpHeaders().apply {
          contentDisposition =
            ContentDisposition
              .builder("inline")
              .filename(FilenameUtils.getName(resourceName), StandardCharsets.UTF_8)
              .build()
          set("Content-Security-Policy", "script-src 'none'; object-src 'none';")
        },
      ).contentType(getMediaTypeOrDefault(res.mediaType))
      .setNotModified(media)
      .body(bytes)
  }

  @Operation(summary = "Download book file", description = "Download the book file.", tags = [OpenApiConfiguration.TagNames.BOOKS])
  @GetMapping(
    value = [
      "api/v1/books/{bookId}/file",
      "api/v1/books/{bookId}/file/*",
      "opds/v1.2/books/{bookId}/file/*",
      "opds/v2/books/{bookId}/file",
      "opds/v2/books/{bookId}/file/*",
    ],
    produces = [MediaType.APPLICATION_OCTET_STREAM_VALUE],
  )
  @PreAuthorize("hasRole('FILE_DOWNLOAD')")
  fun downloadBookFile(
    @AuthenticationPrincipal principal: KomgaPrincipal,
    @PathVariable bookId: String,
    request: HttpServletRequest,
  ): ResponseEntity<Resource> = getBookFileInternal(principal, bookId, request)

  fun getBookFileInternal(
    principal: KomgaPrincipal,
    bookId: String,
    request: HttpServletRequest,
  ): ResponseEntity<Resource> =
    bookRepository.findByIdOrNull(bookId)?.let { book ->
      contentRestrictionChecker.checkContentRestrictionBook(principal.user, book)
      try {
        val media = mediaRepository.findById(book.id)
        with(FileSystemResource(book.path)) {
          if (!exists()) throw FileNotFoundException(path)
          val lastModified = lastModified()
          // Spring answers Range requests for a FileSystemResource, but ignores If-Range.
          // When If-Range doesn't match, send the whole file: an InputStreamResource is never split into ranges.
          // It opens the file lazily, so a 304 answer leaves no open handle.
          val body = if (ifRangeMatches(request, lastModified)) this else InputStreamResource { inputStream }
          ResponseEntity
            .ok()
            .headers(
              HttpHeaders().apply {
                contentDisposition =
                  ContentDisposition
                    .builder("attachment")
                    .filename(book.path.name, StandardCharsets.UTF_8)
                    .build()
              },
            ).contentType(getMediaTypeOrDefault(media.mediaType))
            .lastModified(lastModified)
            .apply { if (body is InputStreamResource) contentLength(this@with.contentLength()) }
            .body(body)
        }
      } catch (ex: FileNotFoundException) {
        logger.warn(ex) { "File not found: $book" }
        throw ResponseStatusException(HttpStatus.NOT_FOUND, "File not found, it may have moved")
      }
    } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  /**
   * True when the request has no If-Range header, or when it holds the file's Last-Modified date.
   * This endpoint sends no ETag, so an entity tag never matches.
   */
  private fun ifRangeMatches(
    request: HttpServletRequest,
    lastModified: Long,
  ): Boolean {
    if (request.getHeader(HttpHeaders.IF_RANGE) == null) return true
    val ifRangeDate = runCatching { request.getDateHeader(HttpHeaders.IF_RANGE) }.getOrDefault(-1L)
    return ifRangeDate != -1L && ifRangeDate / 1000 == lastModified / 1000
  }

  @Operation(summary = "Get book progression", description = "The Progression API is a proposed standard for OPDS 2 and Readium. It is used by the Epub Reader.", tags = [OpenApiConfiguration.TagNames.BOOK_WEBPUB])
  @GetMapping(
    value = [
      "api/v1/books/{bookId}/progression",
      "opds/v2/books/{bookId}/progression",
    ],
    produces = [MEDIATYPE_PROGRESSION_JSON_VALUE],
  )
  fun getBookProgression(
    @AuthenticationPrincipal principal: KomgaPrincipal,
    @PathVariable bookId: String,
  ): ResponseEntity<R2Progression> =
    bookRepository.findByIdOrNull(bookId)?.let { book ->
      contentRestrictionChecker.checkContentRestrictionBook(principal.user, book)

      readProgressRepository.findByBookIdAndUserIdOrNull(bookId, principal.user.id)?.let {
        ResponseEntity.ok(it.toR2Progression())
      } ?: ResponseEntity.noContent().build()
    } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

  @Operation(summary = "Mark book progression", description = "The Progression API is a proposed standard for OPDS 2 and Readium. It is used by the Epub Reader.", tags = [OpenApiConfiguration.TagNames.BOOK_WEBPUB])
  @PutMapping(
    value = [
      "api/v1/books/{bookId}/progression",
      "opds/v2/books/{bookId}/progression",
    ],
  )
  @ResponseStatus(HttpStatus.NO_CONTENT)
  fun updateBookProgression(
    @AuthenticationPrincipal principal: KomgaPrincipal,
    @PathVariable bookId: String,
    @RequestBody progression: R2Progression,
  ) {
    bookRepository.findByIdOrNull(bookId)?.let { book ->
      contentRestrictionChecker.checkContentRestrictionBook(principal.user, book)

      try {
        bookLifecycle.markProgression(book, principal.user, progression)
      } catch (e: IllegalStateException) {
        throw ResponseStatusException(HttpStatus.CONFLICT, e.message)
      } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
      }
    } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
  }
}
