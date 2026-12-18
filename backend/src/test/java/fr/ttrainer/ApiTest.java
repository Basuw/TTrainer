package fr.ttrainer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import fr.ttrainer.coach.CoachModel;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"server.servlet.session.cookie.secure=false",
        "ttrainer.coach.daily-messages=3"})
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
class ApiTest {
    // Unique à chaque lancement : la base de test peut déjà contenir le compte d'un lancement précédent.
    static final String ADMIN = "admin-" + System.nanoTime() + "@example.test";

    @DynamicPropertySource
    static void admin(DynamicPropertyRegistry registry) { registry.add("ttrainer.admin-email", () -> ADMIN); }
    private static final String PROFILE = """
            {"level":"INTERMEDIATE","weeklyMinutes":240,"maxWeeklyMinutes":480,"days":["TUESDAY","WEDNESDAY","FRIDAY","SUNDAY"],
             "longDay":"SUNDAY","refDistanceM":10000,"refTimeSec":3000,"ftp":220,"cssSec":115,"maxHr":190}""";

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate db;
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Paris"));

    class Browser {
        final CookieManager cookies = new CookieManager();
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        String email = UUID.randomUUID() + "@example.test";
        // Chaque navigateur a sa propre adresse (le serveur suit X-Forwarded-For venant de localhost, comme derrière Caddy) :
        // la limite d'inscriptions par adresse ne bloque pas la suite de tests.
        final String ip = "10.0." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250);
        final String password = "mot de passe de test";

        HttpResponse<String> call(String method, String path, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            request.header("X-Forwarded-For", ip);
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
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/activities/import")).header("X-Forwarded-For", ip)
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

    /** Abonne le compte jusqu'à la fin du mois prochain (pas encore de paiement : c'est fait en base). */
    private void subscribe(Browser b) {
        db.update("update app_user set subscribed_until = ? where email = ?", java.sql.Date.valueOf(today.plusMonths(1)), b.email);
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
        assertEquals(400, b.call("PATCH", path, "{\"feedbackPain\":5}").statusCode()); // où ?
        assertEquals(400, b.call("PATCH", path, "{\"feedbackPain\":5,\"feedbackPainArea\":\"nez\"}").statusCode());
        b.ok("PATCH", path, "{\"feedbackPain\":5,\"feedbackPainArea\":\"knee\"}");
        JsonNode health = b.ok("GET", "/api/health", null);
        assertEquals(5, health.get("pain").asInt());
        assertEquals("knee", health.get("pains").get(0).get("area").asString());
        assertEquals("NEW", health.get("form").get("state").asString());
        JsonNode plan = b.ok("GET", "/api/plan", null);
        assertEquals("NEW", plan.get("form").get("state").asString());
        plan.get("workouts").valueStream().filter(w -> w.get("date").asString().equals(today.toString()) && w.get("status").asString().equals("PLANNED"))
                .forEach(w -> assertTrue(plan.get("advice").get(w.get("id").asString()).asString().startsWith("Douleur"), "la douleur règle le conseil du jour"));
        b.ok("PATCH", path, "{\"feedbackPain\":0}");
        assertEquals(0, b.ok("GET", "/api/health", null).get("pains").size());
        assertEquals(400, b.call("DELETE", path, null).statusCode()); // faite : on la garde
        // Glisser une séance faite : vers un autre jour passé, jamais dans le futur.
        assertEquals(400, b.call("PATCH", path, "{\"date\":\"" + today.plusDays(1) + "\"}").statusCode());
        assertEquals(today.minusDays(1).toString(), b.ok("PATCH", path, "{\"date\":\"" + today.minusDays(1) + "\"}").get("date").asString());

        JsonNode other = b.ok("POST", "/api/workouts", climbing.replace(today.toString(), today.plusDays(3).toString()));
        // Une séance pas faite glissée vers un autre jour redevient à faire.
        b.ok("PATCH", "/api/workouts/" + other.get("id").asLong(), "{\"status\":\"SKIPPED\"}");
        assertEquals("PLANNED", b.ok("PATCH", "/api/workouts/" + other.get("id").asLong(), "{\"date\":\"" + today.plusDays(4) + "\"}").get("status").asString());
        b.ok("DELETE", "/api/workouts/" + other.get("id").asLong(), null);
        assertTrue(b.ok("GET", "/api/plan", null).get("workouts").valueStream().noneMatch(w -> w.get("id").asLong() == other.get("id").asLong()));

        // Une séance ajoutée à la main survit au recalcul du plan (profil puis course modifiés).
        long kept = b.ok("POST", "/api/workouts", climbing.replace(today.toString(), today.plusDays(5).toString())).get("id").asLong();
        b.ok("PUT", "/api/profile", PROFILE.replace("\"weeklyMinutes\":240", "\"weeklyMinutes\":260"));
        b.ok("POST", "/api/races", race("Semi", 120, "HALF_MARATHON"));
        assertTrue(b.ok("GET", "/api/plan", null).get("workouts").valueStream()
                .anyMatch(w -> w.get("id").asLong() == kept && w.get("date").asString().equals(today.plusDays(5).toString())), "séance manuelle gardée");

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
    void activiteFaiteAvecMusclesExercicesEtSeries() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        JsonNode exercises = b.ok("GET", "/api/exercises", null);
        assertTrue(exercises.size() >= 40);
        assertTrue(exercises.valueStream().allMatch(e -> !e.get("tips").isEmpty() && !e.get("muscles").isEmpty()));

        String gym = """
                {"date":"%s","sport":"STRENGTH","title":"Muscu haut du corps","done":true,"steps":[{"minutes":50,"zone":"Z3"}],
                 "log":{"muscles":["chest","triceps"],"exercises":[{"exercise":"push_up","sets":[{"reps":15},{"reps":12}]},
                 {"exercise":"bench_press","sets":[{"reps":8,"weightKg":60.5}]},{"exercise":"plank","sets":[{"seconds":60}]}]}}""";
        JsonNode done = b.ok("POST", "/api/workouts", gym.formatted(today.minusDays(3)));
        assertEquals("DONE", done.get("status").asString());
        assertEquals(60.5, done.get("log").get("exercises").get(1).get("sets").get(0).get("weightKg").asDouble());
        assertEquals(List.of("chest", "triceps"), done.get("log").get("muscles").valueStream().map(JsonNode::asString).toList());

        assertEquals(400, b.call("POST", "/api/workouts", gym.formatted(today.plusDays(1))).statusCode()); // faite, mais demain
        assertEquals(400, b.call("POST", "/api/workouts", gym.formatted(today).replace("triceps", "nez")).statusCode());
        assertEquals(400, b.call("POST", "/api/workouts", gym.formatted(today).replace("push_up", "inconnu")).statusCode());
        assertEquals(400, b.call("POST", "/api/workouts", gym.formatted(today).replace("60.5", "900")).statusCode());

        String run = "{\"date\":\"%s\",\"sport\":\"RUN\",\"title\":\"Footing\",\"done\":true,\"distanceM\":10200,\"steps\":[{\"minutes\":55,\"zone\":\"Z2\"}]}";
        JsonNode footing = b.ok("POST", "/api/workouts", run.formatted(today));
        assertEquals(10200, footing.get("distanceM").asInt());
        assertEquals(400, b.call("POST", "/api/workouts", run.formatted(today).replace("10200", "0")).statusCode());
    }

    @Test
    void objectifsEtTempsDEntrainementRealisables() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE); // 50 min au 10 km, 8 h par semaine au plus
        String marathon = "{\"name\":\"M\",\"date\":\"%s\",\"format\":\"MARATHON\",\"priority\":\"A\",\"targetSec\":%d}";
        JsonNode easy = b.ok("POST", "/api/races/check", marathon.formatted(today.plusWeeks(16), 5 * 3600));
        assertEquals("EASY", easy.get("verdict").asString());
        assertTrue(easy.get("predictedSec").asInt() > 3 * 3600);
        assertEquals("IMPOSSIBLE", b.ok("POST", "/api/races/check", marathon.formatted(today.plusWeeks(16), 9000)).get("verdict").asString());
        assertEquals(400, b.call("POST", "/api/races", marathon.formatted(today.plusWeeks(16), 9000)).statusCode()); // 2 h 30 : refusé
        long id = b.ok("POST", "/api/races", marathon.formatted(today.plusWeeks(16), 4 * 3600)).get("id").asLong();
        assertNotNull(b.ok("GET", "/api/plan", null).get("feasibility").get(String.valueOf(id)).get("verdict"));

        // Trop de séances pour le temps maximum : refusé, avec le minimum nécessaire.
        String busy = PROFILE.replace("\"maxHr\":190}", "\"maxHr\":190,\"sessions\":{\"RUN\":6,\"STRENGTH\":3,\"SWIM\":2}}").replace("\"maxWeeklyMinutes\":480", "\"maxWeeklyMinutes\":240");
        assertTrue(b.ok("POST", "/api/profile/check", busy).get("minimumWeekMinutes").asInt() > 240);
        assertEquals(400, b.call("PUT", "/api/profile", busy).statusCode());
    }

    @Test
    void leCoachModifieLePlanEtLeRecalculLeGarde() throws Exception {
        Browser b = new Browser().register();
        subscribe(b);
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
            assertTrue(message.contains("Forme calculée : NEW"), "le contexte donne la forme");
            assertTrue(message.endsWith("Décale mon footing et ajoute du gainage."));
            tools.call("move_workout", Map.of("id", id, "date", moved.toString()));
            tools.call("add_workout", Map.of("date", today.plusDays(2).toString(), "sport", "STRENGTH", "title", "Gainage",
                    "purpose", "Tronc solide.", "steps", List.of(Map.of("label", "Planche", "minutes", 10, "zone", "Z3"))));
            // Séance faite hier, racontée au coach : elle compte pour la forme ; pas plus de 30 jours en arrière.
            tools.call("add_workout", Map.of("date", today.minusDays(1).toString(), "sport", "RUN", "title", "Footing", "purpose", "Fait.",
                    "steps", List.of(Map.of("label", "Footing", "minutes", 30, "zone", "Z2")), "done", true, "rpe", 4));
            assertThrows(CoachModel.ToolError.class, () -> tools.call("add_workout", Map.of("date", today.minusDays(40).toString(), "sport", "RUN",
                    "title", "Vieux", "purpose", "", "steps", List.of(Map.of("label", "x", "minutes", 10, "zone", "Z2")), "done", true)));
            // Les garde-fous renvoient une erreur au modèle au lieu d'agir.
            assertThrows(CoachModel.ToolError.class, () -> tools.call("move_workout", Map.of("id", id, "date", today.plusDays(90).toString())));
            assertThrows(CoachModel.ToolError.class, () -> tools.call("remove_workout", Map.of("id", 999_999_999)));
            assertThrows(CoachModel.ToolError.class, () -> tools.call("add_workout", Map.of("date", today.toString(), "sport", "RUN",
                    "title", "Trop dur", "purpose", "", "steps", List.of(Map.of("label", "x", "minutes", 10, "zone", "Z9")))));
            return "C'est fait : footing décalé et gainage ajouté.";
        });
        JsonNode exchange = b.ok("POST", "/api/coach/messages", "{\"text\":\"Décale mon footing et ajoute du gainage.\"}");
        assertEquals(2, exchange.size());
        assertEquals(3, exchange.get(1).get("actions").size());

        // Changer le profil recalcule le plan : les changements du coach restent.
        b.ok("PUT", "/api/profile", PROFILE.replace("\"maxWeeklyMinutes\":480", "\"maxWeeklyMinutes\":500"));
        JsonNode workouts = b.ok("GET", "/api/plan", null).get("workouts");
        JsonNode movedWorkout = workouts.valueStream().filter(w -> w.get("id").asLong() == id).findFirst().orElseThrow();
        assertEquals(moved.toString(), movedWorkout.get("date").asString());
        assertTrue(movedWorkout.get("locked").asBoolean());
        assertTrue(workouts.valueStream().anyMatch(w -> w.get("origin").asString().equals("COACH") && w.get("title").asString().equals("Gainage")));
        JsonNode past = workouts.valueStream().filter(w -> w.get("title").asString().equals("Footing") && w.get("origin").asString().equals("COACH")).findFirst().orElseThrow();
        assertEquals("DONE", past.get("status").asString());
        assertEquals(4, past.get("feedbackRpe").asInt());

        JsonNode status = b.ok("GET", "/api/coach", null);
        assertTrue(status.get("enabled").asBoolean());
        assertEquals(2, status.get("messages").size());
        assertEquals(400, b.call("POST", "/api/coach/messages", "{\"text\":\"\"}").statusCode());
        b.ok("DELETE", "/api/coach", null);
        assertEquals(0, b.ok("GET", "/api/coach", null).get("messages").size());
    }

    @Test
    void coachReserveAuxAbonnesAvecQuotaEtAdminSansGardeFou() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        assertFalse(b.ok("GET", "/api/me", null).get("subscribed").asBoolean());
        assertFalse(b.ok("GET", "/api/coach", null).get("subscribed").asBoolean());
        assertEquals(403, b.call("POST", "/api/coach/messages", "{\"text\":\"Salut\"}").statusCode());

        subscribe(b);
        assertTrue(b.ok("GET", "/api/me", null).get("subscribed").asBoolean());
        for (int i = 0; i < 3; i++) b.ok("POST", "/api/coach/messages", "{\"text\":\"Salut\"}");
        assertEquals(429, b.call("POST", "/api/coach/messages", "{\"text\":\"Encore\"}").statusCode());
        b.ok("DELETE", "/api/coach", null); // effacer l'historique ne rend pas de messages
        assertEquals(429, b.call("POST", "/api/coach/messages", "{\"text\":\"Encore\"}").statusCode());
        assertEquals(0, b.ok("GET", "/api/coach", null).get("remainingToday").asInt());

        // L'administrateur : abonné d'office, sans quota, et il peut garder un objectif ou un temps jugés impossibles.
        Browser admin = new Browser();
        admin.email = ADMIN;
        admin.register();
        JsonNode me = admin.ok("GET", "/api/me", null);
        assertTrue(me.get("admin").asBoolean() && me.get("subscribed").asBoolean());
        assertFalse(b.ok("GET", "/api/me", null).get("admin").asBoolean());
        String busy = PROFILE.replace("\"maxHr\":190}", "\"maxHr\":190,\"sessions\":{\"RUN\":6,\"STRENGTH\":3,\"SWIM\":2}}").replace("\"maxWeeklyMinutes\":480", "\"maxWeeklyMinutes\":240");
        admin.ok("PUT", "/api/profile", busy);
        for (int i = 0; i < 4; i++) admin.ok("POST", "/api/coach/messages", "{\"text\":\"Salut\"}");
        assertTrue(admin.ok("GET", "/api/coach", null).get("remainingToday").isNull());
        String marathon = "{\"name\":\"M\",\"date\":\"%s\",\"format\":\"MARATHON\",\"priority\":\"A\",\"targetSec\":9000}".formatted(today.plusWeeks(16));
        assertEquals("IMPOSSIBLE", admin.ok("POST", "/api/races/check", marathon).get("verdict").asString());
        admin.ok("POST", "/api/races", marathon);
        b.ok("PUT", "/api/profile", PROFILE);
        assertEquals(400, b.call("POST", "/api/races", marathon).statusCode());

        // Espace admin : invisible pour les autres, il offre ou retire l'abonnement.
        assertEquals(404, b.call("GET", "/api/admin/users", null).statusCode());
        JsonNode account = admin.ok("GET", "/api/admin/users", null).valueStream()
                .filter(u -> u.get("email").asString().equals(b.email)).findFirst().orElseThrow();
        String path = "/api/admin/users/" + account.get("id").asLong() + "/subscription";
        assertEquals(404, b.call("PUT", path, "{\"until\":null}").statusCode());
        assertEquals(400, admin.call("PUT", path, "{\"until\":\"%s\"}".formatted(today.minusDays(1))).statusCode());
        assertFalse(admin.ok("PUT", path, "{\"until\":null}").get("subscribed").asBoolean());
        assertFalse(b.ok("GET", "/api/me", null).get("subscribed").asBoolean());
        assertEquals(403, b.call("POST", "/api/coach/messages", "{\"text\":\"Salut\"}").statusCode());
        assertTrue(admin.ok("PUT", path, "{\"until\":\"%s\"}".formatted(today.plusYears(1))).get("subscribed").asBoolean());
        assertTrue(b.ok("GET", "/api/me", null).get("subscribed").asBoolean());
    }

    @Test
    void bilanDeLaSemaineRegleLaSuiteEtLeCoachRelit() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        b.ok("POST", "/api/races", race("10 km", 70, "RUN_10K"));
        subscribe(b);
        // Recule de deux semaines les séances des deux semaines à venir : la semaine passée a des séances prévues, aucune faite.
        LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        long userId = db.queryForObject("select id from app_user where email = ?", Long.class, b.email);
        assertTrue(db.update("update workout set date = date - 14 where user_id = ? and date < ?", userId, java.sql.Date.valueOf(monday.plusWeeks(2))) > 0);
        long later = b.ok("GET", "/api/plan", null).get("workouts").valueStream()
                .filter(w -> LocalDate.parse(w.get("date").asString()).isAfter(today.plusDays(7))).findFirst().orElseThrow().get("id").asLong();

        SCRIPT.add((message, tools) -> {
            assertTrue(message.contains("<bilan_automatique>") && message.contains("allégée"));
            // La relecture ne touche que les 7 prochains jours.
            assertThrows(CoachModel.ToolError.class, () -> tools.call("move_workout", Map.of("id", later, "date", today.plusDays(10).toString())));
            return "Semaine blanche : on allège pour repartir.";
        });
        JsonNode first = b.ok("POST", "/api/week-review", null);
        assertTrue(first.get("created").asBoolean());
        JsonNode review = first.get("review");
        assertEquals("EASE", review.get("adjust").asString());
        assertEquals(0, review.get("sessionsDone").asInt());
        assertTrue(review.get("sessionsPlanned").asInt() > 0);
        assertEquals("Semaine blanche : on allège pour repartir.", first.get("coach").get("content").asString());

        JsonNode again = b.ok("POST", "/api/week-review", null); // une fois par semaine
        assertFalse(again.get("created").asBoolean());
        assertTrue(again.get("coach").isNull());
        assertEquals(1, b.ok("GET", "/api/coach", null).get("messages").size());
        b.ok("POST", "/api/coach/messages", "{\"text\":\"Merci\"}"); // deux messages du coach de suite : l'historique est fusionné

        // Sans historique ni abonnement : bilan vide, pas de coach.
        Browser c = new Browser().register();
        assertEquals(204, c.call("POST", "/api/week-review", null).statusCode()); // pas de profil
        c.ok("PUT", "/api/profile", PROFILE);
        JsonNode empty = c.ok("POST", "/api/week-review", null);
        assertTrue(empty.get("review").get("message").isNull());
        assertTrue(empty.get("coach").isNull());
    }

    @Test
    void fractionneEnBouclesEtZonesPersonnelles() throws Exception {
        Browser b = new Browser().register();
        b.ok("PUT", "/api/profile", PROFILE);
        JsonNode zones = b.ok("GET", "/api/zones", null);
        assertTrue(zones.get("custom").isNull());
        assertEquals(5, zones.get("computed").get("bike").size());

        String swim = """
                {"date":"%s","sport":"SWIM","title":"Pyramide","done":true,"blocks":[
                 {"steps":[{"label":"Échauffement","meters":300,"zone":"Z2"}]},
                 {"repeat":8,"steps":[{"label":"100 m","meters":100,"zone":"Z4"},{"label":"Récup","seconds":20,"zone":"Z1"}]}]}""".formatted(today);
        JsonNode done = b.ok("POST", "/api/workouts", swim);
        assertEquals("DONE", done.get("status").asString());
        assertEquals("QUALITY", done.get("type").asString());
        assertEquals(8, done.get("blocks").get(1).get("repeat").asInt());
        assertEquals(1100, done.get("distanceM").asInt(), "300 m + 8 × 100 m");
        assertEquals(400, b.call("POST", "/api/workouts", swim.replace("\"done\":true,", "\"done\":true,\"elevationM\":200,")).statusCode(), "pas de D+ en natation");
        assertEquals(400, b.call("POST", "/api/workouts", swim.replace("\"meters\":300,", "\"meters\":300,\"seconds\":60,")).statusCode(), "durée ou distance, pas les deux");
        assertEquals(400, b.call("POST", "/api/workouts", swim.replace("\"repeat\":8", "\"repeat\":80")).statusCode());

        String bike = """
                {"run":null,"swim":null,"hr":null,"bike":[{"low":100,"high":140},{"low":141,"high":180},{"low":181,"high":210},{"low":211,"high":240},{"low":241,"high":300}]}""";
        assertEquals(400, b.call("PUT", "/api/zones", bike.replace("\"low\":241,\"high\":300", "\"low\":300,\"high\":241")).statusCode());
        assertEquals(211, b.ok("PUT", "/api/zones", bike).get("custom").get("bike").get(3).get("low").asInt());
        String intervals = """
                {"date":"%s","sport":"BIKE","title":"Seuil","elevationM":650,"blocks":[{"repeat":4,"steps":[{"minutes":8,"zone":"Z4"},{"minutes":3,"zone":"Z1"}]}]}""".formatted(today.plusDays(1));
        JsonNode seuil = b.ok("POST", "/api/workouts", intervals);
        assertEquals(650, seuil.get("elevationM").asInt());
        JsonNode step = seuil.get("blocks").get(0).get("steps").get(0);
        assertEquals(211, step.get("low").asInt(), "les watts viennent de la zone choisie");
        assertEquals(240, step.get("high").asInt());
        assertTrue(b.ok("PUT", "/api/zones", "{}").get("custom").isNull(), "tout vider : retour au calcul");
    }
}
