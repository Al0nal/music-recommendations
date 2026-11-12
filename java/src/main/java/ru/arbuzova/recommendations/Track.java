package ru.arbuzova.recommendations;

import java.util.List;

record Track(long id, long genreId, String title, boolean archived, List<Long> artistIds) {
    Track {
        artistIds = List.copyOf(artistIds);
        if (artistIds.isEmpty()) {
            throw new IllegalArgumentException("В каталоге у трека " + id + " отсутствует исполнитель.");
        }
    }
}
