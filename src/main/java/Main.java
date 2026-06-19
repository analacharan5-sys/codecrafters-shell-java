else if (command.equals("cd")) {
    if (parts.length > 1) {
        Path target = Path.of(parts[1]);

        if (!target.isAbsolute()) {
            target = currentDirectory.resolve(target);
        }

        target = target.normalize();

        if (Files.isDirectory(target)) {
            currentDirectory = target;
        } else {
            System.out.println("cd: " + parts[1] + ": No such file or directory");
        }
    }
}