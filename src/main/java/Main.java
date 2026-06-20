import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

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

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("jobs");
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

            if (job.process.isAlive()) {
                String line = formatJobLine(job, marker, "Running", job.commandString + " &");
                printStdout(line, stdoutRedirectFile, stdoutAppend);

                remainingJobs.add(job);
            } else {
                job.process.waitFor();

                String line = formatJobLine(job, marker, "Done", job.commandString);
                printStdout(line, stdoutRedirectFile, stdoutAppend);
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
        Scanner sc = new Scanner(System.in);

        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapCompletedJobs(null, false);

            System.out.print("$ ");

            String input = sc.nextLine();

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

        sc.close();
    }
}