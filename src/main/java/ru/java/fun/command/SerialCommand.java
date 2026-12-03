package ru.java.fun.command;

import picocli.CommandLine;
import picocli.CommandLine.Option;
import ru.java.fun.service.NfoService;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.MovieBase;
import ru.java.fun.service.model.Season;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;

@CommandLine.Command(
        name = "serial",
        aliases = "sr",
        mixinStandardHelpOptions = true,
        description = "Scrap tv show info"
)
public class SerialCommand extends AbstractMediaCommand {

    @SuppressWarnings("unused")
    @Option(
            names = {"-n", "--name"},
            description = "Serial name"
    )
    private String name;

    @SuppressWarnings("unused")
    @Option(
            names = {"-d", "--directory"},
            description = "Directory with serial",
            required = true
    )
    private Path file;

    @SuppressWarnings("unused")
    @Option(
            names = {"-s", "--special", "--with-special"},
            description = "Include special"
    )
    private boolean withSpecial;

    public String getName() {
        return name;
    }

    public Path getFile() {
        return file;
    }

    public boolean isWithSpecial() {
        return withSpecial;
    }

    @Override
    protected Integer execute() throws Exception {
        NfoService service = new NfoService(log(), api());
        var serial = service.findSerial(getFile(), getName());
        var seasons = api().findSeasonsById(serial.getId())
                .stream()
                .filter(s -> withSpecial || s.getNumber() > 0)
                .collect(Collectors.toList());
        Set<Integer> lockedSeasons = service.readSeasonLocks(getFile());
        service.fillSerial(getFile(), extensions, serial, seasons, lockedSeasons);
        return 0;
    }

}
