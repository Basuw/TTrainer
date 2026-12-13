package fr.ttrainer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Parcours complet sur un vrai serveur et un vrai PostgreSQL. Ignoré si DB_URL n'est pas défini. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.servlet.session.cookie.secure=false")
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
class ApiTest {
    private static final String PROFILE = """
            {"level":"INTERMEDIATE","weeklyMinutes":240,"maxWeeklyMinutes":480,"days":["TUESDAY","WEDNESDAY","FRIDAY","SUNDAY"],
             "longDay":"SUNDAY","refDistanceM":10000,"refTimeSec":3000,"ftp":220,"cssSec":115,"maxHr":190}""";

    @LocalServerPort
    int port;
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Paris"));

    class Browser {
        final CookieManager cookies = new CookieManager();
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        final String email = UUID.randomUUID() + "@example.test";
        final String password = "mot de passe de test";

        HttpResponse<String> call(String method, String path, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                    .findFirst().ifPresent(c -> request.header("X-XSRF-TOKEN", c.getValue()));
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        JsonNode ok(String method, String path, String body) throws Exception {
            var r = call(method, path, body);
            assertEquals(2, r.statusCode() / 100, method + " " + path + " -> " + r.statusCode() + " " + r.body());
            return r.body().isEmpty() ? null : JsonMapper.shared().readTree(r.body());
        }

        Browser register() throws Exception {
            assertEquals(401, call("GET", "/api/me", null).statusCode());
            ok("POST", "/api/auth/register", "{\"email\":\"%s\",\"password\":\"%s\",\"consent\":true}".formatted(email, password));
            return this;
        }
    }

    private String race(String name, int inDays, String format) {
        return "{\"name\":\"%s\",\"date\":\"%s\",\"format\":\"%s\",\"priority\":\"A\"}".formatted(name, today.plusDays(inDays), format);
    }

    @Test
    void parcoursComplet() throws Exception {
        Browser b = new Browser().register();
        assertFalse(b.ok("GET", "/api/me", null).get("hasProfile").asBoolean());
        assertEquals(400, b.call("POST", "/api/races", race("Trop tôt", 60, "RUN_10K")).statusCode());
        b.ok("PUT", "/api/profile", PROFILE);
        long raceId = b.ok("POST", "/api/races", race("Semi; de test, à Lyon", 83, "HALF_MARATHON")).get("id").asLong();
        assertEquals(409, b.call("POST", "/api/races", race("Doublon", 83, "RUN_10K")).statusCode());
        assertEquals(400, b.call("POST", "/api/races", race("Passée", -1, "RUN_10K")).statusCode());

        JsonNode plan = b.ok("GET", "/api/plan", null);
        assertTrue(plan.get("weeks").size() >= 12);
        JsonNode first = plan.get("workouts").get(0);
        assertFalse(LocalDate.parse(first.get("date").asString()).isBefore(today));
        String path = "/api/workouts/" + first.get("id").asLong();
        if (!first.get("date").asString().equals(today.toString())) {
            assertEquals(400, b.call("PATCH", path, "{\"status\":\"DONE\"}").statusCode());
            b.ok("PATCH", path, "{\"date\":\"" + today + "\"}");
        }
        b.ok("PATCH", path, "{\"status\":\"DONE\"}");

        // Ajouter une course recalcule la suite sans toucher à la séance faite, ni en créer de doublon.
        b.ok("POST", "/api/races", race("Triathlon", 150, "TRI_M"));
        plan = b.ok("GET", "/api/plan", null);
        int done = 0, sameDay = 0;
        for (JsonNode w : plan.get("workouts")) {
            if (w.get("status").asString().equals("DONE")) done++;
            if (w.get("date").asString().equals(first.get("date").asString()) && w.get("sport").asString().equals("RUN")) sameDay++;
        }
        assertEquals(1, done);
        assertTrue(sameDay <= 1);

        String feed = b.ok("GET", "/api/calendar", null).get("path").asString();
        var ics = new Browser().call("GET", feed, null);
        assertEquals(200, ics.statusCode());
        assertTrue(ics.headers().firstValue("Content-Type").orElseThrow().startsWith("text/calendar"));
        assertEquals(plan.get("workouts").size(), ics.body().split("BEGIN:VEVENT", -1).length - 1);
        assertTrue(ics.body().replace("\r\n ", "").contains("SUMMARY:Jour de course : Semi\\; de test\\, à Lyon"));
        for (String line : ics.body().split("\r\n")) assertTrue(line.getBytes(StandardCharsets.UTF_8).length <= 75, line);
        b.ok("POST", "/api/calendar/rotate", null);
        assertEquals(404, new Browser().call("GET", feed, null).statusCode());

        b.ok("DELETE", "/api/races/" + raceId, null);
        assertEquals(1, b.ok("GET", "/api/plan", null).get("races").size());
        assertTrue(b.ok("GET", "/api/me/export", null).get("workouts").size() > 0);

        b.ok("POST", "/api/auth/logout", null);
        assertEquals(401, b.call("GET", "/api/plan", null).statusCode());
        String credentials = "{\"email\":\"%s\",\"password\":\"%s\"}";
        assertEquals(401, b.call("POST", "/api/auth/login", credentials.formatted(b.email, "mauvais")).statusCode());
        b.ok("POST", "/api/auth/login", credentials.formatted(b.email.toUpperCase(), b.password));
        assertEquals(400, b.call("POST", "/api/me/delete", "{\"password\":\"mauvais\"}").statusCode());
        b.ok("POST", "/api/me/delete", "{\"password\":\"%s\"}".formatted(b.password));
        assertEquals(401, b.call("POST", "/api/auth/login", credentials.formatted(b.email, b.password)).statusCode());
    }

    @Test
    void chacunNeVoitQueSesDonnees() throws Exception {
        Browser alice = new Browser().register(), bob = new Browser().register();
        alice.ok("PUT", "/api/profile", PROFILE);
        bob.ok("PUT", "/api/profile", PROFILE);
        long race = alice.ok("POST", "/api/races", race("Alice", 60, "RUN_10K")).get("id").asLong();
        long workout = alice.ok("GET", "/api/plan", null).get("workouts").get(0).get("id").asLong();

        assertEquals(0, bob.ok("GET", "/api/plan", null).get("workouts").size());
        assertEquals(404, bob.call("DELETE", "/api/races/" + race, null).statusCode());
        assertEquals(404, bob.call("PUT", "/api/races/" + race, race("Bob", 61, "RUN_5K")).statusCode());
        assertEquals(404, bob.call("PATCH", "/api/workouts/" + workout, "{\"status\":\"SKIPPED\"}").statusCode());
    }

    @Test
    void refuseLesRequetesSansJetonCsrfEtLesProfilsIncoherents() throws Exception {
        Browser b = new Browser().register();
        assertEquals(400, b.call("PUT", "/api/profile", PROFILE.replace("\"refTimeSec\":3000", "\"refTimeSec\":600")).statusCode());
        assertEquals(400, b.call("PUT", "/api/profile", PROFILE.replace("\"longDay\":\"SUNDAY\"", "\"longDay\":\"MONDAY\"")).statusCode());
        assertEquals(400, b.call("PUT", "/api/profile", PROFILE.replace("\"level\":\"INTERMEDIATE\"", "\"level\":\"DIEU\"")).statusCode());
        b.cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN")).toList()
                .forEach(c -> b.cookies.getCookieStore().remove(URI.create("http://localhost:" + port), c));
        assertEquals(403, b.call("PUT", "/api/profile", PROFILE).statusCode());
    }
}
