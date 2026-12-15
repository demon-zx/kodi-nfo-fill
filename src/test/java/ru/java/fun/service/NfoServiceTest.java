package ru.java.fun.service;

import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.java.fun.service.model.Episode;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.MovieBase;
import ru.java.fun.service.model.Page;
import ru.java.fun.service.model.Season;
import ru.java.fun.service.model.Status;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class NfoServiceTest {

    @TempDir
    Path dir;

    @Test
    void fillMovieDoesNotWriteFilesInDryRun() throws Exception {
        Path movieFile = Files.createFile(dir.resolve("Movie.mkv"));
        try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
            NfoService service = service(httpClient, true);
            service.fillMovie(movieFile, null, null);
        }
        Assertions.assertEquals(List.of("Movie.mkv"), fileNames(dir));
    }

    @Test
    void fillMovieWritesNfoWithoutDryRun() throws Exception {
        Path movieFile = Files.createFile(dir.resolve("Movie.mkv"));
        try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
            NfoService service = service(httpClient, false);
            service.fillMovie(movieFile, null, null);
        }
        Assertions.assertEquals(List.of("Movie.mkv", "Movie.nfo"), fileNames(dir));
    }

    @Test
    void fillSerialDoesNotWriteFilesInDryRun() throws Exception {
        Path serialDir = Files.createDirectory(dir.resolve("Serial"));
        Files.createFile(serialDir.resolve("Serial S01E01.mkv"));
        try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
            NfoService service = service(httpClient, true);
            service.fillSerial(serialDir, Set.of("mkv"), serial(), seasons(), Set.of());
        }
        Assertions.assertEquals(List.of("Serial S01E01.mkv"), fileNames(serialDir));
    }

    @Test
    void fillSerialWritesNfoWithoutDryRun() throws Exception {
        Path serialDir = Files.createDirectory(dir.resolve("Serial"));
        Files.createFile(serialDir.resolve("Serial S01E01.mkv"));
        try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
            NfoService service = service(httpClient, false);
            service.fillSerial(serialDir, Set.of("mkv"), serial(), seasons(), Set.of());
        }
        Assertions.assertEquals(
                List.of("Serial S01E01.mkv", "Serial S01E01.nfo", "tvshow.nfo"),
                fileNames(serialDir)
        );
    }

    private NfoService service(CloseableHttpClient httpClient, boolean dryRun) {
        Logger log = new PrintStreamLogger(new PrintWriter(new ByteArrayOutputStream()), Logger.Level.INFO);
        return new NfoService(log, new FakeDataService(), new ImageService(httpClient, "test"), dryRun);
    }

    private Movie serial() {
        return movie(true);
    }

    private Movie movie(boolean serial) {
        return new Movie(
                "1",
                "Movie",
                2020,
                "Movie",
                Status.ENDED,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                serial
        );
    }

    private List<Season> seasons() {
        return List.of(new Season(1, List.of(
                new Episode(1, "Pilot", null, null, OffsetDateTime.MIN)
        )));
    }

    private List<String> fileNames(Path directory) throws Exception {
        try (Stream<Path> files = Files.list(directory)) {
            return files
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    private static final class FakeDataService implements DataService {

        private final Movie movie = new Movie(
                "1",
                "Movie",
                2020,
                "Movie",
                Status.ENDED,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                false
        );

        @Override
        public List<Season> findSeasonsById(String id) {
            return List.of();
        }

        @Override
        public Page<MovieBase> findByQuery(String query, int page, int limit) {
            return new Page<>(1, limit, page, 1, List.of(movie));
        }

        @Override
        public Movie findMovieById(String id) {
            return movie;
        }
    }
}
