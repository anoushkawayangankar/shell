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
            }
            else if (input.startsWith( "type echo")|| input.startsWith( "type exit")){
                System.out.println(input.substring(5) + ": shell built-in command");
            }
                    
            }
            else {
                System.out.println(input + ": command not found");
            }

        }
    }