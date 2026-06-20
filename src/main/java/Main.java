import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class Main {

    static class Token {
        String text;
        boolean quoted;

        Token(String text, boolean quoted) {
            this.text = text;
            this.quoted = quoted;
        }
    }

    static class ParsedLine {
        List<String> tokens;
        File stdoutRedirectFile;
        File stderrRedirectFile;
        boolean stdoutAppend;
        boolean stderrAppend;
        boolean background;

        ParsedLine(
                List<String> tokens,
                File stdoutRedirectFile,
                File stderrRedirectFile,
                boolean stdoutAppend,
                boolean stderrAppend,
                boolean background
        ) {
            this.tokens = tokens;
            this.stdoutRedirectFile = stdoutRedirectFile;
            this.stderrRedirectFile = stderrRedirectFile;
            this.stdoutAppend = stdoutAppend;
            this.stderrAppend = stderrAppend;
            this.background = background;
        }
    }

    static class Job {
        int jobNumber;
        Process process;
        String commandString;

        Job(int jobNumber, Process process, String commandString) {
            this.jobNumber = jobNumber;
            this.process = process;
            this.commandString = commandString;
        }
    }

    static List<Job> jobs = new ArrayList<>();

    static boolean rawModeEnabled = false;
    static String originalTerminalConfig = null;

    static String lastCompletionPrefix = "";
    static boolean waitingForSecondTab = false;

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("jobs");
    }

    public static void enableRawMode() {
        try {
            Process getConfig = new ProcessBuilder("sh", "-c", "stty -g < /dev/tty").start();
            originalTerminalConfig = new String(getConfig.getInputStream().readAllBytes()).trim();

            if (getConfig.waitFor() == 0 && !originalTerminalConfig.isEmpty()) {
                Process setRaw = new ProcessBuilder(
                        "sh",
                        "-c",
                        "stty -echo -icanon min 1 time 0 < /dev/tty"
                ).start();

                if (setRaw.waitFor() == 0) {
                    rawModeEnabled = true;
                }
            }
        } catch (Exception ignored) {
            rawModeEnabled = false;
        }
    }

    public static void restoreTerminal() {
        if (!rawModeEnabled || originalTerminalConfig == null) {
            return;
        }

        try {
            new ProcessBuilder(
                    "sh",
                    "-c",
                    "stty " + originalTerminalConfig + " < /dev/tty"
            ).start().waitFor();
        } catch (Exception ignored) {
        }
    }

    public static String readCommandLine() throws Exception {
        StringBuilder input = new StringBuilder();

        while (true) {
            int value = System.in.read();

            if (value == -1) {
                return null;
            }

            char ch = (char) value;

            if (ch == '\n' || ch == '\r') {
                waitingForSecondTab = false;
                lastCompletionPrefix = "";

                if (rawModeEnabled) {
                    System.out.print("\r\n");
                    System.out.flush();
                }

                return input.toString();
            }

            else if (ch == '\t') {
                handleAutocomplete(input);
            }

            else if (ch == 127 || ch == '\b') {
                waitingForSecondTab = false;
                lastCompletionPrefix = "";

                if (input.length() > 0) {
                    input.deleteCharAt(input.length() - 1);

                    if (rawModeEnabled) {
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                }
            }

            else {
                waitingForSecondTab = false;
                lastCompletionPrefix = "";

                input.append(ch);

                if (rawModeEnabled) {
                    System.out.print(ch);
                    System.out.flush();
                }
            }
        }
    }

    public static void ringBell() {
        System.out.print('\u0007');
        System.out.flush();
    }

    public static List<String> getAutocompleteMatches(String prefix) {
        List<String> matches = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String[] builtinCompletions = {"echo", "exit"};

        for (String builtin : builtinCompletions) {
            if (builtin.startsWith(prefix) && !seen.contains(builtin)) {
                matches.add(builtin);
                seen.add(builtin);
            }
        }

        String path = System.getenv("PATH");

        if (path != null) {
            String[] directories = path.split(File.pathSeparator);

            for (String directory : directories) {
                File dir = new File(directory);

                if (!dir.exists() || !dir.isDirectory()) {
                    continue;
                }

                File[] files = dir.listFiles();

                if (files == null) {
                    continue;
                }

                for (File file : files) {
                    String name = file.getName();

                    if (name.startsWith(prefix)
                            && file.isFile()
                            && file.canExecute()
                            && !seen.contains(name)) {

                        matches.add(name);
                        seen.add(name);
                    }
                }
            }
        }

        Collections.sort(matches);
        return matches;
    }

    public static String longestCommonPrefix(List<String> words) {
        if (words.isEmpty()) {
            return "";
        }

        String prefix = words.get(0);

        for (int i = 1; i < words.size(); i++) {
            String word = words.get(i);
            int j = 0;

            while (j < prefix.length()
                    && j < word.length()
                    && prefix.charAt(j) == word.charAt(j)) {
                j++;
            }

            prefix = prefix.substring(0, j);

            if (prefix.isEmpty()) {
                break;
            }
        }

        return prefix;
    }

    public static void handleAutocomplete(StringBuilder input) {
        String current = input.toString();

        if (current.contains(" ")) {
            ringBell();
            waitingForSecondTab = false;
            lastCompletionPrefix = "";
            return;
        }

        List<String> matches = getAutocompleteMatches(current);

        if (matches.isEmpty()) {
            ringBell();
            waitingForSecondTab = false;
            lastCompletionPrefix = "";
            return;
        }

        if (matches.size() == 1) {
            String match = matches.get(0);
            String suffix = match.substring(current.length()) + " ";

            input.append(suffix);
            System.out.print(suffix);
            System.out.flush();

            waitingForSecondTab = false;
            lastCompletionPrefix = "";
            return;
        }

        String lcp = longestCommonPrefix(matches);

        if (lcp.length() > current.length()) {
            String suffix = lcp.substring(current.length());

            input.append(suffix);
            System.out.print(suffix);
            System.out.flush();

            waitingForSecondTab = false;
            lastCompletionPrefix = "";
            return;
        }

        if (!waitingForSecondTab || !current.equals(lastCompletionPrefix)) {
            ringBell();
            waitingForSecondTab = true;
            lastCompletionPrefix = current;
            return;
        }

        System.out.print("\r\n");
        System.out.print(String.join("  ", matches));
        System.out.print("\r\n");
        System.out.print("$ ");
        System.out.print(input.toString());
        System.out.flush();

        waitingForSecondTab = false;
        lastCompletionPrefix = "";
    }

    public static int getNextJobNumber() {
        int maxJobNumber = 0;

        for (Job job : jobs) {
            if (job.jobNumber > maxJobNumber) {
                maxJobNumber = job.jobNumber;
            }
        }

        return maxJobNumber + 1;
    }

    public static List<Token> parseInput(String input) {
        List<Token> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuote = false;
        boolean insideDoubleQuote = false;
        boolean tokenStarted = false;
        boolean tokenQuoted = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (insideSingleQuote) {
                if (ch == '\'') {
                    insideSingleQuote = false;
                } else {
                    current.append(ch);
                }

                tokenStarted = true;
                tokenQuoted = true;
            }

            else if (insideDoubleQuote) {
                if (ch == '"') {
                    insideDoubleQuote = false;
                }

                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append(ch);
                        }
                    } else {
                        current.append(ch);
                    }
                }

                else {
                    current.append(ch);
                }

                tokenStarted = true;
                tokenQuoted = true;
            }

            else {
                if (ch == '\'') {
                    insideSingleQuote = true;
                    tokenStarted = true;
                    tokenQuoted = true;
                }

                else if (ch == '"') {
                    insideDoubleQuote = true;
                    tokenStarted = true;
                    tokenQuoted = true;
                }

                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    } else {
                        current.append(ch);
                    }

                    tokenStarted = true;
                }

                else if (Character.isWhitespace(ch)) {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }
                }

                else if (!tokenStarted
                        && (ch == '1' || ch == '2')
                        && i + 1 < input.length()
                        && input.charAt(i + 1) == '>') {

                    if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                        tokens.add(new Token(ch + ">>", false));
                        i += 2;
                    } else {
                        tokens.add(new Token(ch + ">", false));
                        i++;
                    }
                }

                else if (ch == '>') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        tokens.add(new Token(">>", false));
                        i++;
                    } else {
                        tokens.add(new Token(">", false));
                    }
                }

                else if (ch == '&') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    tokens.add(new Token("&", false));
                }

                else if (ch == '|') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    tokens.add(new Token("|", false));
                }

                else {
                    current.append(ch);
                    tokenStarted = true;
                }
            }
        }

        if (tokenStarted) {
            tokens.add(new Token(current.toString(), tokenQuoted));
        }

        return tokens;
    }

    public static File resolveFilePath(String path, File currentDirectory) throws Exception {
        File file = new File(path);

        if (!file.isAbsolute()) {
            file = new File(currentDirectory, path);
        }

        return file.getCanonicalFile();
    }

    public static ParsedLine handleRedirection(List<Token> parsedTokens, File currentDirectory) throws Exception {
        List<Token> commandTokenObjects = new ArrayList<>();

        File stdoutRedirectFile = null;
        File stderrRedirectFile = null;

        boolean stdoutAppend = false;
        boolean stderrAppend = false;

        for (int i = 0; i < parsedTokens.size(); i++) {
            Token token = parsedTokens.get(i);
            String text = token.text;

            if (!token.quoted && (text.equals(">") || text.equals("1>"))) {
                if (i + 1 < parsedTokens.size()) {
                    stdoutRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stdoutAppend = false;
                    i++;
                }
            }

            else if (!token.quoted && (text.equals(">>") || text.equals("1>>"))) {
                if (i + 1 < parsedTokens.size()) {
                    stdoutRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stdoutAppend = true;
                    i++;
                }
            }

            else if (!token.quoted && text.equals("2>")) {
                if (i + 1 < parsedTokens.size()) {
                    stderrRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stderrAppend = false;
                    i++;
                }
            }

            else if (!token.quoted && text.equals("2>>")) {
                if (i + 1 < parsedTokens.size()) {
                    stderrRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    stderrAppend = true;
                    i++;
                }
            }

            else {
                commandTokenObjects.add(token);
            }
        }

        boolean background = false;

        if (!commandTokenObjects.isEmpty()) {
            Token last = commandTokenObjects.get(commandTokenObjects.size() - 1);

            if (!last.quoted && last.text.equals("&")) {
                background = true;
                commandTokenObjects.remove(commandTokenObjects.size() - 1);
            }
        }

        List<String> commandTokens = new ArrayList<>();

        for (Token token : commandTokenObjects) {
            commandTokens.add(token.text);
        }

        return new ParsedLine(
                commandTokens,
                stdoutRedirectFile,
                stderrRedirectFile,
                stdoutAppend,
                stderrAppend,
                background
        );
    }

    public static void prepareRedirectFile(File file, boolean append) throws Exception {
        if (file == null) {
            return;
        }

        if (append) {
            file.createNewFile();
        } else {
            new FileOutputStream(file, false).close();
        }
    }

    public static void printStdout(String text, File stdoutRedirectFile, boolean stdoutAppend) throws Exception {
        if (stdoutRedirectFile == null) {
            System.out.println(text);
        } else {
            FileWriter writer = new FileWriter(stdoutRedirectFile, true);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    public static void printStderr(String text, File stderrRedirectFile, boolean stderrAppend) throws Exception {
        if (stderrRedirectFile == null) {
            System.err.println(text);
        } else {
            FileWriter writer = new FileWriter(stderrRedirectFile, true);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    public static void writeBytesToStdout(byte[] data, File stdoutRedirectFile) throws Exception {
        if (stdoutRedirectFile == null) {
            System.out.write(data);
            System.out.flush();
        } else {
            FileOutputStream fos = new FileOutputStream(stdoutRedirectFile, true);
            fos.write(data);
            fos.close();
        }
    }

    public static void writeBytesToStderr(byte[] data, File stderrRedirectFile) throws Exception {
        if (stderrRedirectFile == null) {
            System.err.write(data);
            System.err.flush();
        } else {
            FileOutputStream fos = new FileOutputStream(stderrRedirectFile, true);
            fos.write(data);
            fos.close();
        }
    }

    public static void writeLine(OutputStream out, String line) throws Exception {
        out.write(line.getBytes(StandardCharsets.UTF_8));
        out.write(System.lineSeparator().getBytes(StandardCharsets.UTF_8));
    }

    public static String findExecutable(String command) {
        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

        String[] directories = path.split(File.pathSeparator);

        for (String directory : directories) {
            File file = new File(directory, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    public static boolean canExecuteCommand(String command, File currentDirectory) {
        if (command.contains("/")) {
            File file = new File(command);

            if (!file.isAbsolute()) {
                file = new File(currentDirectory, command);
            }

            return file.exists() && file.isFile() && file.canExecute();
        }

        return findExecutable(command) != null;
    }

    public static int findPipeIndex(List<String> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equals("|")) {
                return i;
            }
        }

        return -1;
    }

    public static List<List<String>> splitPipelineCommands(List<String> tokens) {
        List<List<String>> commands = new ArrayList<>();
        List<String> current = new ArrayList<>();

        for (String token : tokens) {
            if (token.equals("|")) {
                commands.add(current);
                current = new ArrayList<>();
            } else {
                current.add(token);
            }
        }

        commands.add(current);
        return commands;
    }

    public static boolean pipelineHasBuiltin(List<List<String>> commands) {
        for (List<String> command : commands) {
            if (!command.isEmpty() && isBuiltin(command.get(0))) {
                return true;
            }
        }

        return false;
    }

    public static void executeBuiltinToStream(
            List<String> tokens,
            File currentDirectory,
            OutputStream out,
            OutputStream err
    ) throws Exception {
        if (tokens.isEmpty()) {
            return;
        }

        String command = tokens.get(0);

        if (command.equals("echo")) {
            List<String> echoArgs = new ArrayList<>();

            for (int i = 1; i < tokens.size(); i++) {
                echoArgs.add(tokens.get(i));
            }

            writeLine(out, String.join(" ", echoArgs));
        }

        else if (command.equals("type")) {
            if (tokens.size() < 2) {
                return;
            }

            String argument = tokens.get(1);

            if (isBuiltin(argument)) {
                writeLine(out, argument + " is a shell builtin");
            } else {
                String executablePath = findExecutable(argument);

                if (executablePath != null) {
                    writeLine(out, argument + " is " + executablePath);
                } else {
                    writeLine(out, argument + ": not found");
                }
            }
        }

        else if (command.equals("pwd")) {
            writeLine(out, currentDirectory.getAbsolutePath());
        }

        else if (command.equals("jobs")) {
            printJobsToStream(out);
        }

        else if (command.equals("cd")) {
            if (tokens.size() >= 2) {
                File newDirectory = resolveCdPath(tokens.get(1), currentDirectory);

                if (!newDirectory.exists() || !newDirectory.isDirectory()) {
                    writeLine(err, "cd: " + tokens.get(1) + ": No such file or directory");
                }
            }
        }
    }

    public static byte[] runBuiltinCapture(
            List<String> tokens,
            File currentDirectory,
            byte[] input,
            File stderrRedirectFile
    ) throws Exception {
        ByteArrayOutputStream outputBuffer = new ByteArrayOutputStream();
        ByteArrayOutputStream errorBuffer = new ByteArrayOutputStream();

        executeBuiltinToStream(tokens, currentDirectory, outputBuffer, errorBuffer);

        if (errorBuffer.size() > 0) {
            writeBytesToStderr(errorBuffer.toByteArray(), stderrRedirectFile);
        }

        return outputBuffer.toByteArray();
    }

    public static void copyStream(InputStream in, OutputStream out) {
        try {
            byte[] buffer = new byte[8192];
            int n;

            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }

            out.flush();
        } catch (Exception ignored) {
        }
    }

    public static byte[] runExternalCapture(
            List<String> tokens,
            File currentDirectory,
            byte[] input,
            File stderrRedirectFile
    ) throws Exception {
        String command = tokens.get(0);

        if (!canExecuteCommand(command, currentDirectory)) {
            ByteArrayOutputStream errorBuffer = new ByteArrayOutputStream();
            writeLine(errorBuffer, command + ": command not found");
            writeBytesToStderr(errorBuffer.toByteArray(), stderrRedirectFile);
            return new byte[0];
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);
        processBuilder.directory(currentDirectory);

        Process process = processBuilder.start();

        ByteArrayOutputStream outputBuffer = new ByteArrayOutputStream();
        ByteArrayOutputStream errorBuffer = new ByteArrayOutputStream();

        Thread inputThread = new Thread(() -> {
            try {
                OutputStream processInput = process.getOutputStream();

                if (input != null && input.length > 0) {
                    processInput.write(input);
                }

                processInput.close();
            } catch (Exception ignored) {
            }
        });

        Thread outputThread = new Thread(() -> copyStream(process.getInputStream(), outputBuffer));
        Thread errorThread = new Thread(() -> copyStream(process.getErrorStream(), errorBuffer));

        inputThread.start();
        outputThread.start();
        errorThread.start();

        process.waitFor();

        inputThread.join();
        outputThread.join();
        errorThread.join();

        if (errorBuffer.size() > 0) {
            writeBytesToStderr(errorBuffer.toByteArray(), stderrRedirectFile);
        }

        return outputBuffer.toByteArray();
    }

    public static void runPipelineWithBuiltins(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile
    ) throws Exception {
        List<List<String>> commands = splitPipelineCommands(tokens);

        byte[] currentInput = new byte[0];

        for (List<String> command : commands) {
            if (command.isEmpty()) {
                return;
            }

            if (isBuiltin(command.get(0))) {
                currentInput = runBuiltinCapture(command, currentDirectory, currentInput, stderrRedirectFile);
            } else {
                currentInput = runExternalCapture(command, currentDirectory, currentInput, stderrRedirectFile);
            }
        }

        writeBytesToStdout(currentInput, stdoutRedirectFile);
    }

    public static void runExternalPipeline(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile,
            boolean stdoutAppend,
            boolean stderrAppend,
            boolean background
    ) throws Exception {
        List<List<String>> commands = splitPipelineCommands(tokens);

        for (List<String> command : commands) {
            if (command.isEmpty()) {
                return;
            }

            if (!canExecuteCommand(command.get(0), currentDirectory)) {
                printStderr(command.get(0) + ": command not found", stderrRedirectFile, stderrAppend);
                return;
            }
        }

        List<ProcessBuilder> builders = new ArrayList<>();

        for (List<String> command : commands) {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(currentDirectory);

            if (stderrRedirectFile != null) {
                if (stderrAppend) {
                    builder.redirectError(ProcessBuilder.Redirect.appendTo(stderrRedirectFile));
                } else {
                    builder.redirectError(stderrRedirectFile);
                }
            } else {
                builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            builders.add(builder);
        }

        ProcessBuilder lastBuilder = builders.get(builders.size() - 1);

        if (stdoutRedirectFile != null) {
            if (stdoutAppend) {
                lastBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutRedirectFile));
            } else {
                lastBuilder.redirectOutput(stdoutRedirectFile);
            }
        } else {
            lastBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        List<Process> processes = ProcessBuilder.startPipeline(builders);
        Process lastProcess = processes.get(processes.size() - 1);

        if (background) {
            int jobNumber = getNextJobNumber();
            String commandString = String.join(" ", tokens);

            jobs.add(new Job(jobNumber, lastProcess, commandString));

            System.out.println("[" + jobNumber + "] " + lastProcess.pid());
        } else {
            lastProcess.waitFor();

            for (int i = 0; i < processes.size() - 1; i++) {
                Process process = processes.get(i);

                if (process.isAlive()) {
                    process.destroy();

                    if (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly();
                    }
                } else {
                    process.waitFor();
                }
            }
        }
    }

    public static void runPipeline(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile,
            boolean stdoutAppend,
            boolean stderrAppend,
            boolean background
    ) throws Exception {
        List<List<String>> commands = splitPipelineCommands(tokens);

        if (pipelineHasBuiltin(commands)) {
            runPipelineWithBuiltins(tokens, currentDirectory, stdoutRedirectFile, stderrRedirectFile);
        } else {
            runExternalPipeline(
                    tokens,
                    currentDirectory,
                    stdoutRedirectFile,
                    stderrRedirectFile,
                    stdoutAppend,
                    stderrAppend,
                    background
            );
        }
    }

    public static void runExternalProgram(
            List<String> tokens,
            File currentDirectory,
            File stdoutRedirectFile,
            File stderrRedirectFile,
            boolean stdoutAppend,
            boolean stderrAppend,
            boolean background
    ) throws Exception {
        String command = tokens.get(0);

        if (!canExecuteCommand(command, currentDirectory)) {
            printStderr(command + ": command not found", stderrRedirectFile, stderrAppend);
            return;
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);
        processBuilder.directory(currentDirectory);

        if (stdoutRedirectFile != null) {
            if (stdoutAppend) {
                processBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutRedirectFile));
            } else {
                processBuilder.redirectOutput(stdoutRedirectFile);
            }
        } else {
            processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (stderrRedirectFile != null) {
            if (stderrAppend) {
                processBuilder.redirectError(ProcessBuilder.Redirect.appendTo(stderrRedirectFile));
            } else {
                processBuilder.redirectError(stderrRedirectFile);
            }
        } else {
            processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = processBuilder.start();

        if (background) {
            int jobNumber = getNextJobNumber();

            String commandString = String.join(" ", tokens);

            jobs.add(new Job(jobNumber, process, commandString));

            System.out.println("[" + jobNumber + "] " + process.pid());
        } else {
            process.waitFor();
        }
    }

    public static String getJobMarker(int index, int size) {
        if (index == size - 1) {
            return "+";
        }

        if (index == size - 2) {
            return "-";
        }

        return " ";
    }

    public static String formatJobLine(Job job, String marker, String status, String command) {
        String paddedStatus = String.format("%-24s", status);
        return "[" + job.jobNumber + "]" + marker + "  " + paddedStatus + command;
    }

    public static boolean hasProcessExited(Process process) throws Exception {
        if (process.isAlive()) {
            process.waitFor(100, TimeUnit.MILLISECONDS);
        }

        return !process.isAlive();
    }

    public static void printJobsToStream(OutputStream out) throws Exception {
        List<Job> remainingJobs = new ArrayList<>();
        int size = jobs.size();

        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            String marker = getJobMarker(i, size);

            if (hasProcessExited(job.process)) {
                job.process.waitFor();
                writeLine(out, formatJobLine(job, marker, "Done", job.commandString));
            } else {
                writeLine(out, formatJobLine(job, marker, "Running", job.commandString + " &"));
                remainingJobs.add(job);
            }
        }

        jobs = remainingJobs;
    }

    public static void reapCompletedJobs(File stdoutRedirectFile, boolean stdoutAppend) throws Exception {
        List<Job> remainingJobs = new ArrayList<>();
        int size = jobs.size();

        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);

            if (job.process.isAlive()) {
                remainingJobs.add(job);
            } else {
                job.process.waitFor();

                String marker = getJobMarker(i, size);
                String line = formatJobLine(job, marker, "Done", job.commandString);

                printStdout(line, stdoutRedirectFile, stdoutAppend);
            }
        }

        jobs = remainingJobs;
    }

    public static void printJobs(File stdoutRedirectFile, boolean stdoutAppend) throws Exception {
        List<Job> remainingJobs = new ArrayList<>();
        int size = jobs.size();

        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            String marker = getJobMarker(i, size);

            if (hasProcessExited(job.process)) {
                job.process.waitFor();

                String line = formatJobLine(job, marker, "Done", job.commandString);
                printStdout(line, stdoutRedirectFile, stdoutAppend);
            } else {
                String line = formatJobLine(job, marker, "Running", job.commandString + " &");
                printStdout(line, stdoutRedirectFile, stdoutAppend);

                remainingJobs.add(job);
            }
        }

        jobs = remainingJobs;
    }

    public static File resolveCdPath(String path, File currentDirectory) throws Exception {
        String home = System.getenv("HOME");

        if (path.equals("~")) {
            return new File(home).getCanonicalFile();
        }

        if (path.startsWith("~/")) {
            return new File(home + path.substring(1)).getCanonicalFile();
        }

        File newDirectory = new File(path);

        if (!newDirectory.isAbsolute()) {
            newDirectory = new File(currentDirectory, path);
        }

        return newDirectory.getCanonicalFile();
    }

    public static void main(String[] args) throws Exception {
        enableRawMode();
        Runtime.getRuntime().addShutdownHook(new Thread(Main::restoreTerminal));

        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapCompletedJobs(null, false);

            System.out.print("$ ");
            System.out.flush();

            String input = readCommandLine();

            if (input == null) {
                break;
            }

            if (input.trim().isEmpty()) {
                continue;
            }

            List<Token> parsedTokens = parseInput(input);
            ParsedLine parsedLine = handleRedirection(parsedTokens, currentDirectory);

            List<String> tokens = parsedLine.tokens;

            File stdoutRedirectFile = parsedLine.stdoutRedirectFile;
            File stderrRedirectFile = parsedLine.stderrRedirectFile;

            boolean stdoutAppend = parsedLine.stdoutAppend;
            boolean stderrAppend = parsedLine.stderrAppend;
            boolean background = parsedLine.background;

            if (tokens.isEmpty()) {
                continue;
            }

            prepareRedirectFile(stdoutRedirectFile, stdoutAppend);
            prepareRedirectFile(stderrRedirectFile, stderrAppend);

            if (findPipeIndex(tokens) != -1) {
                runPipeline(
                        tokens,
                        currentDirectory,
                        stdoutRedirectFile,
                        stderrRedirectFile,
                        stdoutAppend,
                        stderrAppend,
                        background
                );
                continue;
            }

            String command = tokens.get(0);

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                List<String> echoArgs = new ArrayList<>();

                for (int i = 1; i < tokens.size(); i++) {
                    echoArgs.add(tokens.get(i));
                }

                printStdout(String.join(" ", echoArgs), stdoutRedirectFile, stdoutAppend);
            }

            else if (command.equals("type")) {
                if (tokens.size() < 2) {
                    continue;
                }

                String argument = tokens.get(1);

                if (isBuiltin(argument)) {
                    printStdout(argument + " is a shell builtin", stdoutRedirectFile, stdoutAppend);
                } else {
                    String executablePath = findExecutable(argument);

                    if (executablePath != null) {
                        printStdout(argument + " is " + executablePath, stdoutRedirectFile, stdoutAppend);
                    } else {
                        printStdout(argument + ": not found", stdoutRedirectFile, stdoutAppend);
                    }
                }
            }

            else if (command.equals("pwd")) {
                printStdout(currentDirectory.getAbsolutePath(), stdoutRedirectFile, stdoutAppend);
            }

            else if (command.equals("cd")) {
                String path;

                if (tokens.size() < 2) {
                    path = "~";
                } else {
                    path = tokens.get(1);
                }

                File newDirectory = resolveCdPath(path, currentDirectory);

                if (newDirectory.exists() && newDirectory.isDirectory()) {
                    currentDirectory = newDirectory;
                } else {
                    printStderr(
                            "cd: " + path + ": No such file or directory",
                            stderrRedirectFile,
                            stderrAppend
                    );
                }
            }

            else if (command.equals("jobs")) {
                printJobs(stdoutRedirectFile, stdoutAppend);
            }

            else {
                runExternalProgram(
                        tokens,
                        currentDirectory,
                        stdoutRedirectFile,
                        stderrRedirectFile,
                        stdoutAppend,
                        stderrAppend,
                        background
                );
            }
        }

        restoreTerminal();
    }
}