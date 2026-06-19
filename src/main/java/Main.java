import java.io.File;
import java.util.Scanner;

public class Main {

    public static boolean isBuiltin(String command) {
        return command.equals("echo") || command.equals("exit") || command.equals("type");
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split(" ", 2);
            String command = parts[0];
            String argument = "";

            if (parts.length > 1) {
                argument = parts[1];
            }

            if (command.equals("exit")) {
                break;
            }

            else if (command.equals("echo")) {
                System.out.println(argument);
            }

            else if (command.equals("type")) {
                if (isBuiltin(argument)) {
                    System.out.println(argument + " is a shell builtin");
                } else {
                    String path = System.getenv("PATH");
                    String[] directories = path.split(File.pathSeparator);

                    boolean found = false;

                    for (String directory : directories) {
                        File file = new File(directory, argument);

                        if (file.exists() && file.isFile() && file.canExecute()) {
                            System.out.println(argument + " is " + file.getAbsolutePath());
                            found = true;
                            break;
                        }
                    }

                    if (!found) {
                        System.out.println(argument + ": not found");
                    }
                }
            }

            else {
                System.out.println(command + ": command not found");
            }
        }

        sc.close();
    }
}