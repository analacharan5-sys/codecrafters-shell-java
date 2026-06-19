import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        
        // 1. Initialize the Shell's Current Working Directory
        Path cwd = Paths.get(System.getProperty("user.dir")).toAbsolutePath();

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();
            
            if (input.equals("exit 0")) {
                break;
            }

            String commandPart = input;
            String outFile = null;
            boolean isAppend = false;
            boolean isStderr = false;

            // Parse Redirection Operators
            if (input.contains(" >> ")) {
                String[] parts = input.split(" >> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
            } else if (input.contains(" 1>> ")) {
                String[] parts = input.split(" 1>> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
            } else if (input.contains(" 2>> ")) {
                String[] parts = input.split(" 2>> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
                isStderr = true;
            } else if (input.contains(" > ")) {
                String[] parts = input.split(" > ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
            } else if (input.contains(" 1> ")) {
                String[] parts = input.split(" 1> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
            } else if (input.contains(" 2> ")) {
                String[] parts = input.split(" 2> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
                isStderr = true;
            }

            List<String> argList = parseArguments(commandPart);
            if (argList.isEmpty()) continue;
            
            String[] cmdArgs = argList.toArray(new String[0]);
            String command = cmdArgs[0];

            // 2. Built-in command: cd
            if (command.equals("cd")) {
                String dirArg = cmdArgs.length > 1 ? cmdArgs[1] : "~";
                
                // Handle the Home directory shortcut
                if (dirArg.startsWith("~")) {
                    dirArg = dirArg.replaceFirst("~", System.getenv("HOME"));
                }
                
                // Resolve path against current working directory (handles both absolute and relative paths)
                Path targetPath = cwd.resolve(dirArg).normalize();
                
                if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                    cwd = targetPath; // Update the shell's state
                } else {
                    System.out.println("cd: " + cmdArgs[1] + ": No such file or directory");
                }
            }
            // 3. Built-in command: echo
            else if (command.equals("echo")) {
                String outputText = "";
                if (argList.size() > 1) {
                    outputText = String.join(" ", argList.subList(1, argList.size()));
                }
                
                if (outFile != null && !isStderr) {
                    Path path = cwd.resolve(outFile).normalize(); // Resolve against CWD
                    if (isAppend) {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                    }
                } else {
                    System.out.println(outputText);
                    
                    if (outFile != null && isStderr) {
                        Path path = cwd.resolve(outFile).normalize(); // Resolve against CWD
                        if (isAppend) {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        } else {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                        }
                    }
                }
            } 
            // 4. External commands
            else {
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                    
                    // Crucial: Tell ProcessBuilder the current working directory!
                    pb.directory(cwd.toFile());