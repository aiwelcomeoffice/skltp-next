package se.skltpnext.experiment001.fixtures;

/** Synthetic fault injection for the experiment's compact signed JWT fixtures. */
public final class SignedJwtFaults {
    private SignedJwtFaults() { }

    public static String badSignature(String jwt) {
        int start = jwt.lastIndexOf('.') + 1;
        if (start == 0 || start == jwt.length()) throw new IllegalArgumentException("Missing signature");
        char changed = jwt.charAt(start) == 'A' ? 'B' : 'A';
        return jwt.substring(0, start) + changed + jwt.substring(start + 1);
    }
}
