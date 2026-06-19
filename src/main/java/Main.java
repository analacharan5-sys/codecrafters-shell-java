private static String[] parseCommand(String input) {
    java.util.List<String> tokens = new java.util.ArrayList<>();
    StringBuilder current = new StringBuilder();

    boolean inSingleQuotes = false;

    for (int i = 0; i < input.length(); i++) {
        char c = input.charAt(i);

        if (c == '\'') {
            inSingleQuotes = !inSingleQuotes;
        } else if (Character.isWhitespace(c) && !inSingleQuotes) {
            if (current.length() > 0) {
                tokens.add(current.toString());
                current.setLength(0);
            }
        } else {
            current.append(c);
        }
    }

    if (current.length() > 0) {
        tokens.add(current.toString());
    }

    return tokens.toArray(new String[0]);
}