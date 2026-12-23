package local.aiusermanager.core.update;

import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict Semantic Versioning 2.0 parser and comparator, allowing a leading v on release tags. */
public final class SemanticVersion implements Comparable<SemanticVersion> {
    private static final Pattern FORMAT = Pattern.compile(
            "^(?:v)?(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?$");
    private final long major, minor, patch;
    private final List<String> prerelease;
    private final String text;

    private SemanticVersion(String text, long major, long minor, long patch, List<String> prerelease) {
        this.text = text;
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.prerelease = prerelease;
    }

    public static SemanticVersion parse(String value) {
        Objects.requireNonNull(value, "value");
        Matcher matcher = FORMAT.matcher(value.trim());
        if (!matcher.matches()) throw new IllegalArgumentException("Invalid semantic version");
        try {
            List<String> prerelease = matcher.group(4) == null ? List.of() : List.of(matcher.group(4).split("\\."));
            for (String identifier : prerelease) {
                if (identifier.matches("[0-9]+") && identifier.length() > 1 && identifier.startsWith("0")) {
                    throw new IllegalArgumentException("Invalid semantic version");
                }
            }
            return new SemanticVersion(value.trim(), Long.parseLong(matcher.group(1)),
                    Long.parseLong(matcher.group(2)), Long.parseLong(matcher.group(3)), prerelease);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid semantic version", e);
        }
    }

    @Override public int compareTo(SemanticVersion other) {
        int result = Long.compare(major, other.major);
        if (result == 0) result = Long.compare(minor, other.minor);
        if (result == 0) result = Long.compare(patch, other.patch);
        if (result != 0) return result;
        if (prerelease.isEmpty() || other.prerelease.isEmpty()) {
            return prerelease.isEmpty() ? (other.prerelease.isEmpty() ? 0 : 1) : -1;
        }
        int count = Math.min(prerelease.size(), other.prerelease.size());
        for (int i = 0; i < count; i++) {
            String left = prerelease.get(i), right = other.prerelease.get(i);
            boolean leftNumeric = left.matches("[0-9]+"), rightNumeric = right.matches("[0-9]+");
            if (leftNumeric && rightNumeric) result = new java.math.BigInteger(left).compareTo(new java.math.BigInteger(right));
            else if (leftNumeric != rightNumeric) result = leftNumeric ? -1 : 1;
            else result = left.compareTo(right);
            if (result != 0) return result;
        }
        return Integer.compare(prerelease.size(), other.prerelease.size());
    }

    @Override public String toString() { return text; }
}
