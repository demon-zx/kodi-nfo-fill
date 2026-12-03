package ru.java.fun;

import picocli.CommandLine;
import ru.java.fun.command.Root;

public class Main {


    public static void main(String[] args) {
        CommandLine commandLine = new CommandLine(new Root());
        commandLine.setCaseInsensitiveEnumValuesAllowed(true);
        commandLine.execute(args);
    }


}