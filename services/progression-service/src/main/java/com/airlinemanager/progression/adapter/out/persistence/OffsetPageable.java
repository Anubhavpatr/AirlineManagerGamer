package com.airlinemanager.progression.adapter.out.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** A {@link Pageable} by row offset (the API pages by 50; the ordering is in the query method). */
record OffsetPageable(long offset, int limit) implements Pageable {

    @Override public int getPageNumber() { return (int) (offset / Math.max(limit, 1)); }
    @Override public int getPageSize() { return limit; }
    @Override public long getOffset() { return offset; }
    @Override public Sort getSort() { return Sort.unsorted(); }
    @Override public Pageable next() { return new OffsetPageable(offset + limit, limit); }
    @Override public Pageable previousOrFirst() { return new OffsetPageable(Math.max(0, offset - limit), limit); }
    @Override public Pageable first() { return new OffsetPageable(0, limit); }
    @Override public Pageable withPage(int pageNumber) { return new OffsetPageable((long) pageNumber * limit, limit); }
    @Override public boolean hasPrevious() { return offset > 0; }
}
