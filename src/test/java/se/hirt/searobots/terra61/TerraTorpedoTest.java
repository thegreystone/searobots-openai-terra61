package se.hirt.searobots.terra61;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import se.hirt.searobots.api.*;

class TerraTorpedoTest {
    @Test void ignoresNearbyContactsUntilClearOfLaunch() {
        var torpedo = new TerraTorpedo();
        torpedo.onLaunch(new TorpedoLaunchContext(null, null, new Vec3(0, 0, -100), 0, 0, "0,2000,-100"));
        var contact = new SonarContact(0.9, 100, 100, true, 0, 0.01, 5, 100, 1, 0, -100,
                SonarContact.Classification.SUBMARINE);
        var output = new RecordingOutput();
        torpedo.onTick(new TorpedoInput() {
            public long tick() { return 100; }
            public double deltaTimeSeconds() { return 0.02; }
            public Pose self() { return Pose.at(0, 100, -100, 0); }
            public Velocity velocity() { return Velocity.ZERO; }
            public double speed() { return 10; }
            public double fuelRemaining() { return 200; }
            public List<SonarContact> activeSonarReturns() { return List.of(contact); }
        }, output);
        assertEquals(0, output.rudder, 1e-9);
        assertFalse(output.ping);
    }
    private static final class RecordingOutput implements TorpedoOutput {
        double rudder; boolean ping;
        public void setRudder(double value) { rudder = value; }
        public void setSternPlanes(double value) { }
        public void setThrottle(double value) { }
        public void activeSonarPing() { ping = true; }
    }
}
