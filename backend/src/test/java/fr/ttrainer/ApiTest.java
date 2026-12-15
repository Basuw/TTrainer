package fr.ttrainer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import fr.ttrainer.coach.CoachModel;
import org.springframework.context.annotation.Bean;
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
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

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

        JsonNode upload(String filename, byte[] content) throws Exception {
            String boundary = "----ttrainer" + UUID.randomUUID();
            var body = new java.io.ByteArrayOutputStream();
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"" + filename
                    + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(content);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/activities/import"))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
            cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                    .findFirst().ifPresent(c -> request.header("X-XSRF-TOKEN", c.getValue()));
            var r = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, r.statusCode(), r.body());
            return JsonMapper.shared().readTree(r.body());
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

    @Test
    void seancesFixesEtImportDeLaMontre() throws Exception {
        Browser b = new Browser().register();
        String profile = PROFILE.replace("\"maxHr\":190}", "\"maxHr\":190,\"sessions\":{\"RUN\":3,\"STRENGTH\":1},"
                + "\"fixedActivities\":[{\"day\":\"WEDNESDAY\",\"sport\":\"OTHER\",\"label\":\"Foot\",\"minutes\":90,\"intensity\":\"HARD\"}]}");
        assertEquals(400, b.call("PUT", "/api/profile", profile.replace("\"label\":\"Foot\",", "")).statusCode());
        JsonNode saved = b.ok("PUT", "/api/profile", profile);
        assertEquals("Foot", saved.get("fixedActivities").get(0).get("label").asString());
        b.ok("POST", "/api/races", race("10 km", 70, "RUN_10K"));
        JsonNode workouts = b.ok("GET", "/api/plan", null).get("workouts");
        boolean foot = false, strength = false;
        for (JsonNode w : workouts) {
            foot |= w.get("sport").asString().equals("OTHER");
            strength |= w.get("sport").asString().equals("STRENGTH");
        }
        assertTrue(foot && strength);

        long start = today.minusDays(3).atStartOfDay(ZoneId.of("Europe/Paris")).toEpochSecond() + 8 * 3600;
        byte[] run = fr.ttrainer.activity.FitFiles.activity(start, com.garmin.fit.Sport.RUNNING, 1500, s -> 1000 / 240.0, s -> 0);
        JsonNode result = b.upload("course.fit", run);
        assertEquals(1, result.get("imported").asInt());
        assertEquals(1, b.upload("course.fit", run).get("duplicates").asInt());

        JsonNode analysis = b.ok("GET", "/api/activities/analysis", null);
        assertEquals(1, analysis.get("activityCount").asInt());
        assertEquals(5000, analysis.get("run").get("distanceM").asInt());
        assertEquals(1200, analysis.get("run").get("timeSec").asInt(), 2);
        assertEquals(182, analysis.get("maxHr").get("value").asInt());
        assertEquals(12, analysis.get("weeks").size());
        assertEquals(1, b.ok("GET", "/api/me/export", null).get("activities").size());

        b.ok("DELETE", "/api/activities", null);
        assertEquals(0, b.ok("GET", "/api/activities", null).size());
    }

    /** Un faux modèle d'IA : chaque test lui donne un script, sans appel à une vraie API. */
    interface Script {
        String run(String message, CoachModel.Tools tools) throws Exception;
    }

    static final Deque<Script> SCRIPT = new ConcurrentLinkedDeque<>();

    @TestConfiguration
    static class FakeCoach {
        @Bean
        CoachModel coachModel() {
            return (system, history, message, tools, executor) -> {
                Script s = SCRIPT.poll();
                try {
                    return s == null ? "Bonjour !" : s.run(message, executor);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
        }
    }

    @Test
    void seancesAjouteesRessentiEtResultats() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        b.ok("POST", "/api/races", race("10 km", 70, "RUN_10K"));

        String climbing = "{\"date\":\"%s\",\"sport\":\"OTHER\",\"title\":\"Escalade\",\"steps\":[{\"minutes\":60,\"zone\":\"Z3\"}]}".formatted(today);
        JsonNode added = b.ok("POST", "/api/workouts", climbing);
        assertEquals("USER", added.get("origin").asString());
        assertEquals(60, added.get("durationMin").asInt());
        assertEquals(400, b.call("POST", "/api/workouts", climbing.replace("Z3", "RACE")).statusCode());
        assertEquals(400, b.call("POST", "/api/workouts", climbing.replace(today.toString(), today.minusDays(1).toString())).statusCode());

        String path = "/api/workouts/" + added.get("id").asLong();
        assertEquals(400, b.call("PATCH", path, "{\"feedbackRpe\":7}").statusCode());
        b.ok("PATCH", path, "{\"status\":\"DONE\"}");
        assertEquals(400, b.call("PATCH", path, "{\"feedbackRpe\":11}").statusCode());
        JsonNode feedback = b.ok("PATCH", path, "{\"feedbackRpe\":7,\"feedbackFeel\":4,\"feedbackNote\":\"Bras lourds\"}");
        assertEquals("Bras lourds", feedback.get("feedbackNote").asString());
        assertEquals(400, b.call("DELETE", path, null).statusCode()); // faite : on la garde

        JsonNode other = b.ok("POST", "/api/workouts", climbing.replace(today.toString(), today.plusDays(3).toString()));
        b.ok("DELETE", "/api/workouts/" + other.get("id").asLong(), null);
        assertTrue(b.ok("GET", "/api/plan", null).get("workouts").valueStream().noneMatch(w -> w.get("id").asLong() == other.get("id").asLong()));

        String result = "{\"date\":\"%s\",\"name\":\"%s\",\"distanceM\":10000,\"timeSec\":%d}";
        b.ok("POST", "/api/performances", result.formatted(today.minusMonths(14), "10 km de l'an dernier", 2700));
        b.ok("POST", "/api/performances", result.formatted(today.minusMonths(2), "10 km de rentrée", 2580));
        assertEquals(400, b.call("POST", "/api/performances", result.formatted(today.minusDays(1), "Trop rapide", 1000)).statusCode());
        assertEquals(409, b.call("POST", "/api/performances", result.formatted(today.minusMonths(2), "Doublon", 2600)).statusCode());

        JsonNode progress = b.ok("GET", "/api/progress", null);
        assertEquals(2, progress.get("results").size());
        JsonNode tenK = progress.get("records").valueStream().filter(r -> r.get("label").asString().equals("10 km")).findFirst().orElseThrow();
        assertEquals(2580, tenK.get("value").asInt());
        assertEquals(10000, progress.get("level").get("distanceM").asInt()); // le résultat de l'an dernier a plus de 12 mois
        assertEquals(2580, progress.get("level").get("timeSec").asInt());
        for (String id : new String[]{"first", "pb", "finish-10000"}) {
            assertTrue(progress.get("trophies").valueStream().anyMatch(t -> t.get("id").asString().equals(id) && t.get("earned").asBoolean()), id);
        }
        assertFalse(progress.get("trophies").valueStream().anyMatch(t -> t.get("id").asString().equals("finish-42195") && t.get("earned").asBoolean()));
        assertEquals(1, progress.get("totals").get("feedbacks").asInt());
    }

    @Test
    void leCoachModifieLePlanEtLeRecalculLeGarde() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        b.ok("POST", "/api/races", race("10 km", 70, "RUN_10K"));
        JsonNode target = b.ok("GET", "/api/plan", null).get("workouts").valueStream()
                .filter(w -> w.get("type").asString().equals("EASY") && LocalDate.parse(w.get("date").asString()).isAfter(today.plusDays(2)))
                .findFirst().orElseThrow();
        long id = target.get("id").asLong();
        LocalDate moved = LocalDate.parse(target.get("date").asString()).plusDays(1);

        SCRIPT.add((message, tools) -> {
            assertTrue(message.startsWith("<contexte>"));
            assertTrue(message.contains("#" + id + " "), "le contexte donne les identifiants des séances");
            assertTrue(message.endsWith("Décale mon footing et ajoute du gainage."));
            tools.call("move_workout", Map.of("id", id, "date", moved.toString()));
            tools.call("add_workout", Map.of("date", today.plusDays(2).toString(), "sport", "STRENGTH", "title", "Gainage",
                    "purpose", "Tronc solide.", "steps", List.of(Map.of("label", "Planche", "minutes", 10, "zone", "Z3"))));
            // Les garde-fous renvoient une erreur au modèle au lieu d'agir.
            assertThrows(CoachModel.ToolError.class, () -> tools.call("move_workout", Map.of("id", id, "date", today.plusDays(90).toString())));
            assertThrows(CoachModel.ToolError.class, () -> tools.call("remove_workout", Map.of("id", 999_999_999)));
            assertThrows(CoachModel.ToolError.class, () -> tools.call("add_workout", Map.of("date", today.toString(), "sport", "RUN",
                    "title", "Trop dur", "purpose", "", "steps", List.of(Map.of("label", "x", "minutes", 10, "zone", "Z9")))));
            return "C'est fait : footing décalé et gainage ajouté.";
        });
        JsonNode exchange = b.ok("POST", "/api/coach/messages", "{\"text\":\"Décale mon footing et ajoute du gainage.\"}");
        assertEquals(2, exchange.size());
        assertEquals(2, exchange.get(1).get("actions").size());

        // Changer le profil recalcule le plan : les changements du coach restent.
        b.ok("PUT", "/api/profile", PROFILE.replace("\"maxWeeklyMinutes\":480", "\"maxWeeklyMinutes\":500"));
        JsonNode workouts = b.ok("GET", "/api/plan", null).get("workouts");
        JsonNode movedWorkout = workouts.valueStream().filter(w -> w.get("id").asLong() == id).findFirst().orElseThrow();
        assertEquals(moved.toString(), movedWorkout.get("date").asString());
        assertTrue(movedWorkout.get("locked").asBoolean());
        assertTrue(workouts.valueStream().anyMatch(w -> w.get("origin").asString().equals("COACH") && w.get("title").asString().equals("Gainage")));

        JsonNode status = b.ok("GET", "/api/coach", null);
        assertTrue(status.get("enabled").asBoolean());
        assertEquals(2, status.get("messages").size());
        assertEquals(400, b.call("POST", "/api/coach/messages", "{\"text\":\"\"}").statusCode());
        b.ok("DELETE", "/api/coach", null);
        assertEquals(0, b.ok("GET", "/api/coach", null).get("messages").size());
    }
}
