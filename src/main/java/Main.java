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

        ParsedLine(List<String> tokens, File stdoutRedirectFile, File stderrRedirectFile) {
            this.tokens = tokens;
            this.stdoutRedirectFile = stdoutRedirectFile;
            this.stderrRedirectFile = stderrRedirectFile;
        }
    }

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd");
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

                else if ((ch == '1' || ch == '2') && i + 1 < input.length() && input.charAt(i + 1) == '>' && !tokenStarted) {
                    tokens.add(new Token(ch + ">", false));
                    i++;
                }

                else if (ch == '>') {
                    if (tokenStarted) {
                        tokens.add(new Token(current.toString(), tokenQuoted));
                        current.setLength(0);
                        tokenStarted = false;
                        tokenQuoted = false;
                    }

                    tokens.add(new Token(">", false));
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
        List<String> commandTokens = new ArrayList<>();

        File stdoutRedirectFile = null;
        File stderrRedirectFile = null;

        for (int i = 0; i < parsedTokens.size(); i++) {
            Token token = parsedTokens.get(i);
            String text = token.text;

            if (!token.quoted && (text.equals(">") || text.equals("1>"))) {
                if (i + 1 < parsedTokens.size()) {
                    stdoutRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    i++;
                }
            }

            else if (!token.quoted && text.equals("2>")) {
                if (i + 1 < parsedTokens.size()) {
                    stderrRedirectFile = resolveFilePath(parsedTokens.get(i + 1).text, currentDirectory);
                    i++;
                }
            }

            else {
                commandTokens.add(text);
            }
        }

        return new ParsedLine(commandTokens, stdoutRedirectFile, stderrRedirectFile);
    }

    public static void createOrClearFile(File file) throws Exception {
        if (file != null) {
            new FileOutputStream(file, false).close();
        }
    }

    public static void printStdout(String text, File stdoutRedirectFile) throws Exception {
        if (stdoutRedirectFile == null) {
            System.out.println(text);
        } else {
            FileWriter writer = new FileWriter(stdoutRedirectFile, false);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    public static void printStderr(String text, File stderrRedirectFile) throws Exception {
        if (stderrRedirectFile == null) {
            System.err.println(text);
        } else {
            FileWriter writer = new FileWriter(stderrRedirectFile, false);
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
            File stderrRedirectFile
    ) throws Exception {
        String command = tokens.get(0);

        if (!canExecuteCommand(command, currentDirectory)) {
            printStderr(command + ": command not found", stderrRedirectFile);
            return;
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);
        processBuilder.directory(currentDirectory);

        if (stdoutRedirectFile != null) {
            processBuilder.redirectOutput(stdoutRedirectFile);
        } else {
            processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (stderrRedirectFile != null) {
            processBuilder.redirectError(stderrRedirectFile);
        } else {
            processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = processBuilder.start();
        process.waitFor();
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

            if (tokens.isEmpty()) {
                continue;
            }

            createOrClearFile(stdoutRedirectFile);
            createOrClearFile(stderrRedirectFile);

            String command = tokens.get(0);

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                List<String> echoArgs = new ArrayList<>();

                for (int i = 1; i < tokens.size(); i++) {
                    echoArgs.add(tokens.get(i));
                }

                printStdout(String.join(" ", echoArgs), stdoutRedirectFile);
            }

            else if (command.equals("type")) {
                if (tokens.size() < 2) {
                    continue;
                }

                String argument = tokens.get(1);

                if (isBuiltin(argument)) {
                    printStdout(argument + " is a shell builtin", stdoutRedirectFile);
                } else {
                    String executablePath = findExecutable(argument);

                    if (executablePath != null) {
                        printStdout(argument + " is " + executablePath, stdoutRedirectFile);
                    } else {
                        printStdout(argument + ": not found", stdoutRedirectFile);
                    }
                }
            }

            else if (command.equals("pwd")) {
                printStdout(currentDirectory.getAbsolutePath(), stdoutRedirectFile);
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
                    printStderr("cd: " + path + ": No such file or directory", stderrRedirectFile);
                }
            }

            else {
                runExternalProgram(tokens, currentDirectory, stdoutRedirectFile, stderrRedirectFile);
            }
        }

        sc.close();
    }
}