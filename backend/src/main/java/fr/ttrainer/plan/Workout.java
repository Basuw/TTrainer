package fr.ttrainer.plan;

import fr.ttrainer.engine.Block;
import fr.ttrainer.engine.PlannedWorkout;
import fr.ttrainer.engine.Sport;
import fr.ttrainer.engine.WorkoutType;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;

@Entity
public class Workout {
    public enum Status { PLANNED, DONE, SKIPPED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public Long raceId;
    public String slot;
    public LocalDate date;
    @Enumerated(EnumType.STRING)
    public Sport sport;
    @Enumerated(EnumType.STRING)
    public WorkoutType type;
    public String title;
    public String purpose;
    public int durationMin;
    @Column(name = "distance_m")
    public Integer distanceM;
    @Convert(converter = BlocksConverter.class)
    public List<Block> blocks;
    @Enumerated(EnumType.STRING)
    public Status status;

    static Workout of(long userId, PlannedWorkout p) {
        Workout w = new Workout();
        w.userId = userId;
        w.raceId = p.raceId();
        w.slot = slot(p);
        w.date = p.date();
        w.sport = p.sport();
        w.type = p.type();
        w.title = p.title();
        w.purpose = p.purpose();
        w.durationMin = p.durationMin();
        w.distanceM = p.distanceM();
        w.blocks = p.blocks();
        w.status = Status.PLANNED;
        return w;
    }

    static String slot(PlannedWorkout p) { return p.date() + "-" + p.sport() + "-" + p.type(); }

    static class BlocksConverter implements AttributeConverter<List<Block>, String> {
        private static final JsonMapper JSON = JsonMapper.shared();

        @Override
        public String convertToDatabaseColumn(List<Block> blocks) { return JSON.writeValueAsString(blocks); }

        @Override
        public List<Block> convertToEntityAttribute(String json) { return JSON.readValue(json, new TypeReference<>() {}); }
    }
}
