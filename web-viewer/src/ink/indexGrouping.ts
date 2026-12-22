/**
 * Exact TypeScript port of `NotebookIndexPage.kt` topic grouping helpers.
 * Groups contiguous pages sharing the same normalized base topic title into unified
 * Book Chapter rows while preserving physical page order.
 */

import type { SyncPageRecord } from "../types/models";

export interface IndexedTopicPage {
  displayNumber: number;
  page: SyncPageRecord;
}

export interface TopicIndexGroup {
  stableKey: string;
  baseTitle: string;
  entries: IndexedTopicPage[];
}

const TOPIC_CONTINUATION_SUFFIX =
  /\s*(?:\(\d+\)|\[\s*(?:cont\.?|part\s*\d+)\s*\]|-\s*(?:part\s*\d+|cont\.?)|part\s*\d+|cont\.?)\s*$/i;

export function extractBaseTopicTitle(rawTitle: string, fallbackPageNumber = 1): string {
  const trimmed = rawTitle.trim();
  if (!trimmed) return `Untitled Topic (${fallbackPageNumber})`;
  const cleaned = trimmed.replace(TOPIC_CONTINUATION_SUFFIX, "").trim();
  return cleaned.length > 0 ? cleaned : trimmed;
}

export function formatPageRangeSummary(numbers: number[]): string {
  if (numbers.length === 0) return "";
  const sorted = Array.from(new Set(numbers)).sort((a, b) => a - b);
  const ranges: string[] = [];
  let start = sorted[0];
  let prev = sorted[0];
  const pad = (n: number) => String(n).padStart(2, "0");

  for (let i = 1; i < sorted.length; i++) {
    const cur = sorted[i];
    if (cur === prev + 1) {
      prev = cur;
    } else {
      ranges.push(start === prev ? pad(start) : `${pad(start)}–${pad(prev)}`);
      start = cur;
      prev = cur;
    }
  }
  ranges.push(start === prev ? pad(start) : `${pad(start)}–${pad(prev)}`);
  return ranges.join(", ");
}

export function groupPagesByTopic(sortedPages: SyncPageRecord[]): TopicIndexGroup[] {
  if (sortedPages.length === 0) return [];
  const groups: TopicIndexGroup[] = [];
  let currentKey: string | null = null;
  let currentTitle = "";
  let currentEntries: IndexedTopicPage[] = [];

  sortedPages.forEach((page, idx) => {
    const displayNumber = idx + 1;
    const baseTitle = extractBaseTopicTitle(page.title, displayNumber);
    const normKey = baseTitle.toLowerCase();
    if (currentKey === null || normKey === currentKey) {
      if (currentKey === null) {
        currentKey = normKey;
        currentTitle = baseTitle;
      }
      currentEntries.push({ displayNumber, page });
    } else {
      groups.push({
        stableKey: `grp_${currentEntries[0].page.pageId}`,
        baseTitle: currentTitle,
        entries: currentEntries,
      });
      currentKey = normKey;
      currentTitle = baseTitle;
      currentEntries = [{ displayNumber, page }];
    }
  });

  if (currentEntries.length > 0) {
    groups.push({
      stableKey: `grp_${currentEntries[0].page.pageId}`,
      baseTitle: currentTitle,
      entries: currentEntries,
    });
  }
  return groups;
}
