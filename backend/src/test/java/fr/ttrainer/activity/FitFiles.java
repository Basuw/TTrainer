package fr.ttrainer.activity;

import com.garmin.fit.DateTime;
import com.garmin.fit.FileEncoder;
import com.garmin.fit.FileIdMesg;
import com.garmin.fit.Fit;
import com.garmin.fit.RecordMesg;
import com.garmin.fit.SessionMesg;

import java.io.File;
import java.nio.file.Files;
import java.util.Date;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntUnaryOperator;

/** Fabrique des fichiers .FIT d'essai : une mesure par seconde. */
public final class FitFiles {
    private FitFiles() {}

    /** @param speed vitesse en m/s selon la seconde ; @param power puissance en watts selon la seconde */
    public static byte[] activity(long startEpochSec, com.garmin.fit.Sport sport, int seconds, IntToDoubleFunction speed,
                                  IntUnaryOperator power) throws Exception {
        File file = Files.createTempFile("ttrainer", ".fit").toFile();
        try {
            FileEncoder encoder = new FileEncoder(file, Fit.ProtocolVersion.V2_0);
            FileIdMesg id = new FileIdMesg();
            id.setType(com.garmin.fit.File.ACTIVITY);
            id.setTimeCreated(at(startEpochSec));
            encoder.write(id);
            double distance = 0;
            for (int s = 0; s <= seconds; s++) {
                RecordMesg r = new RecordMesg();
                r.setTimestamp(at(startEpochSec + s));
                r.setDistance((float) distance);
                r.setPower(power.applyAsInt(s));
                r.setHeartRate((short) 150);
                encoder.write(r);
                distance += speed.applyAsDouble(s);
            }
            SessionMesg session = new SessionMesg();
            session.setStartTime(at(startEpochSec));
            session.setTimestamp(at(startEpochSec + seconds));
            session.setSport(sport);
            session.setTotalElapsedTime((float) seconds);
            session.setTotalTimerTime((float) seconds);
            session.setTotalDistance((float) distance);
            session.setMaxHeartRate((short) 182);
            encoder.write(session);
            encoder.close();
            return Files.readAllBytes(file.toPath());
        } finally {
            file.delete();
        }
    }

    private static DateTime at(long epochSec) { return new DateTime(new Date(epochSec * 1000)); }
}
