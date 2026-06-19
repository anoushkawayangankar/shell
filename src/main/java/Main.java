import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();
            if (input.equals("exit")) {
                break;
            } else if (input.startsWith("echo")) {
                System.out.println(input.substring(5));
            } else if (input.startsWith("type")) {
                if(input.substring(5).equals("echo") || input.substring(5).equals("exit") || input.substring(5).equals("type")) {

                System.out.println(input.substring(5) + " is a shell builtin");
            }
            else {
                System.out.println(input.substring(5) + ": not found");
            }
            }
            else {
                System.out.println(input + ": command not found");
            }
        }

    }
}