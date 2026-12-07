package org.gotson.komga.infrastructure.search

import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.search.SearcherManager

inline fun <T> SearcherManager.useSearcher(block: (IndexSearcher) -> T): T {
  val acquired = this.acquire()
  return try {
    block(acquired)
  } finally {
    release(acquired)
  }
}
