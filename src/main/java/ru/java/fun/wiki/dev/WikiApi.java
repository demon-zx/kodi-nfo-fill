package ru.java.fun.wiki.dev;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.List;
import java.util.Map;

/**
 * DTO of ru.wikipedia.org MediaWiki Action API responses (formatversion=2).
 */
public final class WikiApi {
    public static class SearchItem {
        private final long pageid;
        private final String title;
        private final int wordcount;
        private final String snippet;

        @JsonCreator
        public SearchItem(long pageid, String title, int wordcount, String snippet) {
            this.pageid = pageid;
            this.title = title;
            this.wordcount = wordcount;
            this.snippet = snippet;
        }

        public long getPageid() {
            return pageid;
        }

        public String getTitle() {
            return title;
        }

        public int getWordcount() {
            return wordcount;
        }

        public String getSnippet() {
            return snippet;
        }
    }

    public static class SearchResult {
        private final int total;
        private final List<SearchItem> results;

        @JsonCreator
        public SearchResult(int total, List<SearchItem> results) {
            this.total = total;
            this.results = results;
        }

        public int getTotal() {
            return total;
        }

        public List<SearchItem> getResults() {
            return results;
        }
    }

    public static class WikiPage {
        private final long pageid;
        private final String title;
        /**
         * Wikitext content of the main slot, {@code null} for missing pages.
         */
        private final String content;
        /**
         * URL of the page images thumbnail, {@code null} if the page has none.
         */
        private final String thumbnail;
        private final boolean missing;

        @JsonCreator
        public WikiPage(long pageid, String title, String content, String thumbnail, boolean missing) {
            this.pageid = pageid;
            this.title = title;
            this.content = content;
            this.thumbnail = thumbnail;
            this.missing = missing;
        }

        public long getPageid() {
            return pageid;
        }

        public String getTitle() {
            return title;
        }

        public String getContent() {
            return content;
        }

        public String getThumbnail() {
            return thumbnail;
        }

        public boolean isMissing() {
            return missing;
        }
    }

    static final class SearchResponse {
        private final Query query;

        @JsonCreator
        public SearchResponse(Query query) {
            this.query = query;
        }

        public Query getQuery() {
            return query;
        }

        static final class Query {
            private final SearchInfo searchinfo;
            private final List<SearchItem> search;

            @JsonCreator
            public Query(SearchInfo searchinfo, List<SearchItem> search) {
                this.searchinfo = searchinfo;
                this.search = search;
            }

            public SearchInfo getSearchinfo() {
                return searchinfo;
            }

            public List<SearchItem> getSearch() {
                return search;
            }
        }

        static final class SearchInfo {
            private final int totalhits;

            @JsonCreator
            public SearchInfo(int totalhits) {
                this.totalhits = totalhits;
            }

            public int getTotalhits() {
                return totalhits;
            }
        }
    }

    static final class PagesResponse {
        private final Query query;

        @JsonCreator
        public PagesResponse(Query query) {
            this.query = query;
        }

        public Query getQuery() {
            return query;
        }

        static final class Query {
            private final List<PageItem> pages;

            @JsonCreator
            public Query(List<PageItem> pages) {
                this.pages = pages;
            }

            public List<PageItem> getPages() {
                return pages;
            }
        }

        static final class PageItem {
            private final long pageid;
            private final String title;
            private final String missing;
            private final PageImage thumbnail;
            private final List<Revision> revisions;

            @JsonCreator
            public PageItem(long pageid, String title, String missing, PageImage thumbnail, List<Revision> revisions) {
                this.pageid = pageid;
                this.title = title;
                this.missing = missing;
                this.thumbnail = thumbnail;
                this.revisions = revisions;
            }

            public long getPageid() {
                return pageid;
            }

            public String getTitle() {
                return title;
            }

            public boolean isMissing() {
                return missing != null;
            }

            public String getThumbnail() {
                return thumbnail == null ? null : thumbnail.source;
            }

            public String getContent() {
                if (revisions == null) {
                    return null;
                }
                for (Revision revision : revisions) {
                    if (revision.slots == null) {
                        continue;
                    }
                    Slot slot = revision.slots.get("main");
                    if (slot != null) {
                        return slot.content;
                    }
                }
                return null;
            }
        }

        static final class Revision {
            private final Map<String, Slot> slots;

            @JsonCreator
            public Revision(Map<String, Slot> slots) {
                this.slots = slots;
            }
        }

        static final class Slot {
            private final String content;

            @JsonCreator
            public Slot(String content) {
                this.content = content;
            }
        }

        static final class PageImage {
            private final String source;
            private final int width;
            private final int height;

            @JsonCreator
            public PageImage(String source, int width, int height) {
                this.source = source;
                this.width = width;
                this.height = height;
            }
        }
    }
}
