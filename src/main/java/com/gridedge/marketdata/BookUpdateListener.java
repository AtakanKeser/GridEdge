package com.gridedge.marketdata;

import com.gridedge.book.BookView;

/** Told when the local order book of an instrument changed. */
@FunctionalInterface
public interface BookUpdateListener {

    /** Called at most once per flush, with the book in a consistent state. */
    void onBookUpdate(int instrumentId, BookView book);
}
