package ru.java.fun.command;

import org.apache.commons.lang3.StringUtils;
import picocli.CommandLine;

@CommandLine.Command(
        name = "kodi-fill",
        mixinStandardHelpOptions = true,
        showDefaultValues = true,
        description = "Scrap media info and generate nfo files for kodi",
        subcommands = {
                MovieCommand.class,
                SerialCommand.class,
                FakeSerialCommand.class,
                TsvToSerialCommand.class,
                SerialToTsvCommand.class
        }
)
public class Root {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @CommandLine.Option(
            names = {"-u", "--uri"},
            description = "Url for api.kinopoisk.dev"
    )
    protected String uri = "https://api.kinopoisk.dev/v1.4";

    @CommandLine.Option(
            names = {"-t", "--token"},
            description = "Token for api.kinopoisk.dev"
    )
    protected String token;

    @CommandLine.Option(
            names = {"--source"},
            description = "Data source: kp (api.kinopoisk.dev) or wiki (ru.wikipedia.org)",
            defaultValue = "kp",
            paramLabel = "kp|wiki"
    )
    protected Source source = Source.KP;

    @CommandLine.Option(
            names = {"--wiki-uri"},
            description = "Url for MediaWiki Action API"
    )
    protected String wikiUri = "https://ru.wikipedia.org/w/api.php";

    @CommandLine.Option(
            names = {"--wiki-user-agent"},
            description = "User-Agent for ru.wikipedia.org (contact info is required by Wikimedia)"
    )
    protected String wikiUserAgent = "kodi-nfo-fill/1.0 (Java HttpClient)";

    @CommandLine.Option(
            names = {"--dry-run"},
            description = "Test run: fetch data from the source but do not write any files (nfo, images, tsv)"
    )
    protected boolean dryRun;

    public String getUri() {
        return uri;
    }

    public String getToken() {
        return token;
    }

    public Source getSource() {
        return source;
    }

    public String getWikiUri() {
        return wikiUri;
    }

    public String getWikiUserAgent() {
        return wikiUserAgent;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    /**
     * Validates options that depend on each other (picocli can't express this declaratively):
     * the kinopoisk source requires a token.
     */
    void validate() {
        if (source == Source.KP && StringUtils.isBlank(token)) {
            throw new CommandLine.ParameterException(
                    spec.commandLine(),
                    "Token for api.kinopoisk.dev is required for source 'kp', use -t/--token"
            );
        }
    }
}
