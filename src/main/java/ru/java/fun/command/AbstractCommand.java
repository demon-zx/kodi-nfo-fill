package ru.java.fun.command;

import org.apache.http.client.config.RequestConfig;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import picocli.CommandLine;
import ru.java.fun.kinopoisk.dev.ApiClient;
import ru.java.fun.service.DataService;
import ru.java.fun.service.ImageService;
import ru.java.fun.service.KPDDataService;
import ru.java.fun.service.Logger;
import ru.java.fun.service.PrintStreamLogger;
import ru.java.fun.service.WikiDataService;
import ru.java.fun.util.Lazy;
import ru.java.fun.wiki.dev.WikiClient;

import java.time.Duration;
import java.util.concurrent.Callable;

@CommandLine.Command
public abstract class AbstractCommand implements Callable<Integer> {

    @CommandLine.ParentCommand
    Root root;

    @CommandLine.Option(
            names = {"-v", "--verbose"},
            description = "Verbose output"
    )
    protected boolean[] verbose = new boolean[0];

    @CommandLine.Spec
    protected CommandLine.Model.CommandSpec spec;

    private final Lazy<Logger> log = new Lazy<>(() ->{
        CommandLine commandLine = spec.commandLine();
        Logger.Level level = Logger.Level.INFO;
        for (Logger.Level value : Logger.Level.values()) {
            if (value.value() == verbose.length) {
                level = value;
                break;
            }
        }
        return new PrintStreamLogger(commandLine.getOut(), level);
    });

    private final Lazy<ApiClient> api = new Lazy<>(() -> new ApiClient(
            root.getUri(),
            root.getToken(),
            log.get(),
            null,
            Duration.ofSeconds(15),
            Duration.ofSeconds(15)
    ));

    private final Lazy<WikiClient> wiki = new Lazy<>(() -> new WikiClient(
            root.getWikiUri(),
            root.getWikiUserAgent(),
            log.get(),
            Duration.ofSeconds(15),
            Duration.ofSeconds(15)
    ));

    private final Lazy<DataService> dataService = new Lazy<>(() -> {
        if (root.getSource() == Source.WIKI) {
            return new WikiDataService(log(), wiki.get());
        }
        return new KPDDataService(log(), api.get());
    });

    private final Lazy<ImageService> imageService = new Lazy<>(() -> {
        Duration timeout = Duration.ofSeconds(15);
        // cookies не нужны; отключаем, чтобы не ловить предупреждения
        // ResponseProcessCookies о «странных» Expires от Wikimedia
        CloseableHttpClient httpClient = HttpClients.custom()
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout((int) timeout.toMillis())
                        .setSocketTimeout((int) timeout.toMillis())
                        .build())
                .disableCookieManagement()
                .build();
        // для wiki ландшафтные постеры вписываются в портретный холст с прозрачностью
        return new ImageService(httpClient, root.getWikiUserAgent(), root.getSource() == Source.WIKI);
    });

    @Override
    public final Integer call() throws Exception {
        root.validate();
        if (root.isDryRun()) {
            log().println(Logger.Level.INFO, "Dry run: files will not be written");
        }
        return execute();
    }

    protected abstract Integer execute() throws Exception;

    protected Logger log() {
        return log.get();
    }

    /**
     * Data source service picked by {@code --source}: {@code wiki} for ru.wikipedia.org,
     * otherwise {@code kp} (api.kinopoisk.dev). Created lazily and cached per command, so
     * repeated {@code data()} calls share one service (and its caches).
     */
    protected DataService data() {
        return dataService.get();
    }

    /**
     * Image downloading service (posters and previews) over Apache HttpClient, shared
     * by all commands. Created lazily and cached per command.
     */
    protected ImageService images() {
        return imageService.get();
    }
}
