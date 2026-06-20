import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd");
    }

    public static List<String> parseInput(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuote = false;
        boolean insideDoubleQuote = false;
        boolean tokenStarted = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (insideSingleQuote) {
                if (ch == '\'') {
                    insideSingleQuote = false;
                } else {
                    current.append(ch);
                }
                tokenStarted = true;
            }

            else if (insideDoubleQuote) {
                if (ch == '"') {
                    insideDoubleQuote = false;
                    tokenStarted = true;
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

                    tokenStarted = true;
                }

                else {
                    current.append(ch);
                    tokenStarted = true;
                }
            }

            else {
                if (ch == '\'') {
                    insideSingleQuote = true;
                    tokenStarted = true;
                }

                else if (ch == '"') {
                    insideDoubleQuote = true;
                    tokenStarted = true;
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
                        tokens.add(current.toString());
                        current.setLength(0);
                        tokenStarted = false;
                    }
                }

                else {
                    current.append(ch);
                    tokenStarted = true;
                }
            }
        }

        if (tokenStarted) {
            tokens.add(current.toString());
        }

        return tokens;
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

    public static void runExternalProgram(List<String> tokens, File currentDirectory) throws Exception {
        String command = tokens.get(0);

        if (!canExecuteCommand(command, currentDirectory)) {
            System.out.println(command + ": command not found");
            return;
        }

        ProcessBuilder processBuilder = new ProcessBuilder(tokens);

        processBuilder.directory(currentDirectory);

        processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);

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

            List<String> tokens = parseInput(input);

            if (tokens.isEmpty()) {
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

                System.out.println(String.join(" ", echoArgs));
            }

            else if (command.equals("type")) {
                if (tokens.size() < 2) {
                    continue;
                }

                String argument = tokens.get(1);

                if (isBuiltin(argument)) {
                    System.out.println(argument + " is a shell builtin");
                } else {
                    String executablePath = findExecutable(argument);

                    if (executablePath != null) {
                        System.out.println(argument + " is " + executablePath);
                    } else {
                        System.out.println(argument + ": not found");
                    }
                }
            }

            else if (command.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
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
                    System.out.println("cd: " + path + ": No such file or directory");
                }
            }

            else {
                runExternalProgram(tokens, currentDirectory);
            }
        }

        sc.close();
    }
}