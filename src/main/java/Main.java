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

    public static void runExternalProgram(String command, String[] tokens, File currentDirectory) throws Exception {
        String executablePath = findExecutable(command);

        if (executablePath == null) {
            System.out.println(command + ": command not found");
            return;
        }

        List<String> commandWithArgs = new ArrayList<>();

        commandWithArgs.add(command);

        for (int i = 1; i < tokens.length; i++) {
            commandWithArgs.add(tokens[i]);
        }

        ProcessBuilder processBuilder = new ProcessBuilder(commandWithArgs);

        processBuilder.directory(currentDirectory);

        processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);

        Process process = processBuilder.start();
        process.waitFor();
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

            String[] tokens = input.trim().split("\\s+");
            String command = tokens[0];

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                String message = "";

                if (input.length() > 5) {
                    message = input.substring(5);
                }

                System.out.println(message);
            }

            else if (command.equals("type")) {
                if (tokens.length < 2) {
                    continue;
                }

                String argument = tokens[1];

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
                if (tokens.length < 2) {
                    String home = System.getenv("HOME");

                    if (home != null) {
                        currentDirectory = new File(home).getCanonicalFile();
                    }

                    continue;
                }

                String path = tokens[1];

                File newDirectory;

                if (path.equals("~")) {
                    String home = System.getenv("HOME");
                    newDirectory = new File(home);
                }

                else if (path.startsWith("/")) {
                    newDirectory = new File(path);
                }

                else {
                    newDirectory = new File(currentDirectory, path);
                }

                if (newDirectory.exists() && newDirectory.isDirectory()) {
                    currentDirectory = newDirectory.getCanonicalFile();
                } else {
                    System.out.println("cd: " + path + ": No such file or directory");
                }
            }

            else {
                runExternalProgram(command, tokens, currentDirectory);
            }
        }

        sc.close();
    }
}