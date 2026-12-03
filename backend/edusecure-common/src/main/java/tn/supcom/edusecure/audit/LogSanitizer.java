package tn.supcom.edusecure.audit;
/** For bounded diagnostic identifiers only, never arbitrary request bodies or secrets. */
public final class LogSanitizer {
    private LogSanitizer() {}
    public static String identifier(String input) {
        if(input==null) return "unknown";
        return input.substring(0,Math.min(input.length(),128)).replaceAll("[^A-Za-z0-9_.:-]", "_");
    }
}
