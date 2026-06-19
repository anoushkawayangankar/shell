import java.io.File;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd");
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

    public static void runExternalProgram(String command, String[] tokens) throws Exception {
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

        processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);

        Process process = processBuilder.start();
        process.waitFor();
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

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
                String currentDirectory = Paths.get("").toAbsolutePath().normalize().toString();
                System.out.println(currentDirectory);
            }

            else {
                runExternalProgram(command, tokens);
            }
        }

        sc.close();
    }
}