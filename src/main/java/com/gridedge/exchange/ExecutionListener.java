package com.gridedge.exchange;

import com.gridedge.domain.ExecutionReport;

/** Receives the execution reports of a trader's orders. */
@FunctionalInterface
public interface ExecutionListener {

    void onExecutionReport(ExecutionReport report);
}
