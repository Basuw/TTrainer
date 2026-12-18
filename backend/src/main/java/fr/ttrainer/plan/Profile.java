package fr.ttrainer.plan;

import fr.ttrainer.engine.FixedActivity;
import fr.ttrainer.engine.Level;
import fr.ttrainer.engine.Sport;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Entity
public class Profile {
    @Id
    public Long userId;
    @Enumerated(EnumType.STRING)
    public Level level;
    public int weeklyMinutes;
    public int maxWeeklyMinutes;
    /** Jours séparés par des virgules. */
    public String days;
    @Enumerated(EnumType.STRING)
    public DayOfWeek longDay;
    @Column(name = "ref_distance_m")
    public Integer refDistanceM;
    public Integer refTimeSec;
    public Integer ftp;
    public Integer cssSec;
    public Integer maxHr;
    /** Début de la préparation en cours : le volume déclaré vaut à cette date. */
    public LocalDate planStart;
    @Convert(converter = SessionsConverter.class)
    public Map<Sport, Integer> sessions;
    @Convert(converter = FixedConverter.class)
    public List<FixedActivity> fixedActivities;
    /** Niveau par sport ; un sport absent prend {@link #level}. */
    @Convert(converter = LevelsConverter.class)
    public Map<Sport, Level> levels = Map.of();
    /** Zones choisies par l'athlète ; null : calculées depuis les repères. */
    @Convert(converter = ZonesConverter.class)
    public fr.ttrainer.engine.Zones zones;

    static class ZonesConverter implements AttributeConverter<fr.ttrainer.engine.Zones, String> {
        @Override
        public String convertToDatabaseColumn(fr.ttrainer.engine.Zones value) { return value == null ? null : JsonMapper.shared().writeValueAsString(value); }

        @Override
        public fr.ttrainer.engine.Zones convertToEntityAttribute(String json) {
            return json == null ? null : JsonMapper.shared().readValue(json, fr.ttrainer.engine.Zones.class);
        }
    }

    static class SessionsConverter implements AttributeConverter<Map<Sport, Integer>, String> {
        @Override
        public String convertToDatabaseColumn(Map<Sport, Integer> value) { return JsonMapper.shared().writeValueAsString(value); }

        @Override
        public Map<Sport, Integer> convertToEntityAttribute(String json) { return JsonMapper.shared().readValue(json, new TypeReference<>() {}); }
    }

    static class LevelsConverter implements AttributeConverter<Map<Sport, Level>, String> {
        @Override
        public String convertToDatabaseColumn(Map<Sport, Level> value) { return JsonMapper.shared().writeValueAsString(value); }

        @Override
        public Map<Sport, Level> convertToEntityAttribute(String json) { return JsonMapper.shared().readValue(json, new TypeReference<>() {}); }
    }

    static class FixedConverter implements AttributeConverter<List<FixedActivity>, String> {
        @Override
        public String convertToDatabaseColumn(List<FixedActivity> value) { return JsonMapper.shared().writeValueAsString(value); }

        @Override
        public List<FixedActivity> convertToEntityAttribute(String json) { return JsonMapper.shared().readValue(json, new TypeReference<>() {}); }
    }
}
