package com.candidate_manager.hiring.application;

import java.util.List;

public record HiringRequestSummaryPage(List<HiringRequestSummary> items, int page, int size, long totalElements,
                                       int totalPages) {
}
