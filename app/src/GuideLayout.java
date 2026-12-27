/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Modified from AOSP Live TV 4e256ebdeb1333af4f2b9832d61078965e4a672f
// src/com/android/tv/guide/GuideUtils.java (time scaling and focus)
// src/com/android/tv/guide/ProgramManager.java (createProgramEntries)
// Use window-relative times, focus intervals instead of Views, and bounded gaps.
// Merge duplicate listings before layout. No DVR or synthetic programme metadata.
package fi.rembo.openmewtv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class GuideLayout {
    static final long HOUR = 3600000L;
    static final long STEP = HOUR / 2;

    static final class Program {
        final long start, end;
        final String title, description;
        final boolean finnish;

        Program(long start, long end, String title, String description, String languages) {
            this.start = start;
            this.end = end;
            this.title = title == null ? "" : title.trim();
            this.description = description == null ? "" : description.trim();
            // Only use a text locale explicitly supplied by the listing source.
            boolean fi = false;
            if (languages != null) {
                for (String tag : languages.split(",")) {
                    String language = tag.trim().split("[-_]", 2)[0];
                    fi |= language.equalsIgnoreCase("fi") || language.equalsIgnoreCase("fin");
                }
            }
            finnish = fi;
        }

        Program fillMissing(Program other) {
            return new Program(start, end, title.isEmpty() ? other.title : title,
                    description.isEmpty() ? other.description : description, finnish ? "fi" : null);
        }
    }

    static final class Entry {
        final long start, end;
        final Program program;

        Entry(long start, long end, Program program) {
            this.start = start;
            this.end = end;
            this.program = program;
        }

        boolean contains(long time) {
            return start <= time && time < end;
        }
    }

    static List<Entry> entries(List<Program> input, long start, long end) {
        ArrayList<Program> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparingLong((Program p) -> p.start)
                .thenComparingLong(p -> p.end).thenComparing(p -> !p.finnish));
        List<Entry> result = new ArrayList<>();
        long lastEnd = start;
        for (int i = 0; i < sorted.size() && lastEnd < end; ) {
            Program p = sorted.get(i++);
            if (p.start >= end) break;
            if (p.end <= lastEnd || p.end <= p.start) continue;
            while (i < sorted.size()) {
                Program next = sorted.get(i);
                if (next.start != p.start || next.end != p.end) break;
                p = p.fillMissing(next);
                i++;
            }
            if (p.start > lastEnd) result.add(new Entry(lastEnd, p.start, null));
            long until = Math.min(end, p.end);
            result.add(new Entry(Math.max(lastEnd, p.start), until, p));
            lastEnd = until;
        }
        if (lastEnd < end) result.add(new Entry(lastEnd, end, null));
        return result;
    }

    // Convert endpoints separately to avoid accumulated rounding errors.
    static int pixels(long start, long end, int widthPerHour) {
        return (int) (end * widthPerHour / HOUR) - (int) (start * widthPerHour / HOUR);
    }

    static Entry focus(List<Entry> row, long left, long right) {
        Entry best = null;
        long widest = -1;
        boolean contained = false;
        for (Entry e : row) {
            if (e.start <= left && right <= e.end) return e;
            boolean inside = left <= e.start && e.end <= right;
            long overlap = Math.min(e.end, right) - Math.max(e.start, left);
            if (overlap > 0 && ((inside && !contained) || (inside == contained && overlap > widest))) {
                best = e;
                contained = inside;
                widest = overlap;
            }
        }
        return best;
    }
}
