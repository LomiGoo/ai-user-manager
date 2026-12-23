package local.aiusermanager.app;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Application version supplied by the Gradle JAR manifest. */
public final class Version {
    private Version() { }

    public static String current() {
        Properties properties = new Properties();
        try (InputStream stream = Version.class.getResourceAsStream("/app-version.properties")) {
            if (stream == null) throw new IllegalStateException("Application version resource is missing");
            properties.load(stream);
            return properties.getProperty("version");
        } catch (IOException e) {
            throw new IllegalStateException("Could not read application version", e);
        }
    }
}
