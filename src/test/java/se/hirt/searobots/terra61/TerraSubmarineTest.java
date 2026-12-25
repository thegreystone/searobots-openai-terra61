package se.hirt.searobots.terra61;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import se.hirt.searobots.api.*;

class TerraSubmarineTest {
    private static final TerrainMap DEEP_WATER = new TerrainMap(
            new double[] {-1000, -1000, -1000, -1000}, 2, 2, -10000, -10000, 20000);
    private static final TerrainMap SHALLOW_WATER = new TerrainMap(
            new double[] {-200, -200, -200, -200}, 2, 2, -10000, -10000, 20000);
    private static final CurrentField STILL_WATER = new CurrentField(List.of());
    private static final SonarContact TORPEDO = new SonarContact(
            0, 20, 0, false, 23, 0.01, 0, Double.NaN, 0, Double.NaN, Double.NaN,
            SonarContact.Classification.TORPEDO);
    private static final SonarContact TARGET = new SonarContact(
            0, 20, 1000, true, 0, 0.01, 20, Double.NaN, 0.8, 0, -100,
            SonarContact.Classification.SUBMARINE);

    @Test void earlyTorpedoWarningPersistsAndThenExpires() {
        var sub = new TerraSubmarine();
        start(sub, DEEP_WATER);
        var out = new RecordingOutput();

        sub.onTick(input(1000, List.of(TORPEDO), List.of()), out);
        assertTrue(out.planes < 0, "a warning in deep water should command a dive");

        sub.onTick(input(1499, List.of(), List.of()), out);
        assertTrue(out.planes < 0, "the maneuver should persist through a sonar gap");

        sub.onTick(input(1501, List.of(), List.of()), out);
        assertEquals(0, out.planes, 1e-9, "the maneuver should expire without another warning");
    }

    @Test void torpedoContactAfterOwnLaunchDoesNotStartEarlyWarning() {
        var sub = new TerraSubmarine();
        start(sub, DEEP_WATER);
        var out = new RecordingOutput();

        sub.onTick(input(1000, List.of(), List.of(TARGET)), out);
        assertEquals(1, out.launches);

        sub.onTick(input(1001, List.of(TORPEDO), List.of()), out);
        assertEquals(0, out.planes, 1e-9,
                "a torpedo heard after launching could be ours and must not start the depth warning");
    }

    @Test void biasedPassiveRangeDoesNotReplaceRecentActiveFix() {
        var sub = new TerraSubmarine();
        start(sub, DEEP_WATER);
        var out = new RecordingOutput();
        var biasedPassive = new SonarContact(0, 20, 5000, false, 0, 0.01, 3000,
                Double.NaN, 0.3, Double.NaN, Double.NaN, SonarContact.Classification.SUBMARINE);

        sub.onTick(input(1000, List.of(), List.of(TARGET)), out);
        sub.onTick(input(1101, List.of(biasedPassive), List.of()), out);

        assertEquals(2, out.launches, "a poor passive range should not suppress the second shot");
        var coordinates = out.lastMission.split(",");
        assertEquals(1000, Double.parseDouble(coordinates[1]), 1e-9,
                "the firing solution should retain the recent active range");
    }

    @Test void warningInShallowWaterCommandsAnAscent() {
        var sub = new TerraSubmarine();
        start(sub, SHALLOW_WATER);
        var out = new RecordingOutput();

        sub.onTick(input(1000, List.of(TORPEDO), List.of(), SHALLOW_WATER), out);
        assertTrue(out.planes > 0, "the warning should not command a dive into a shallow seabed");
    }

    @Test void emptySubmarineTurnsAwayFromBoundaryButContinuesHuntingInside() {
        var sub = new TerraSubmarine();
        start(sub, DEEP_WATER);
        var out = new RecordingOutput();

        sub.onTick(boundaryInput(0, 6000), out);
        assertTrue(Math.abs(out.rudder) > 0.9, "an unarmed submarine approaching the edge should turn inward");

        sub.onTick(boundaryInput(0, 4000), out);
        assertEquals(0, out.rudder, 1e-9, "inside the area it should continue toward the contact");

        sub.onTick(boundaryInput(8, 6000), out);
        assertEquals(0, out.rudder, 1e-9, "the depleted-weapons rule should not change an armed approach");
    }

    private static SubmarineInput boundaryInput(int torpedoes, double y) {
        return new SubmarineInput() {
            public long tick() { return 1000; }
            public double deltaTimeSeconds() { return 0.02; }
            public SubmarineState self() {
                return new SubmarineState(Pose.at(0, y, -100, 0),
                        new Velocity(new Vec3(0, 12, 0), Vec3.ZERO), 0, 1000, torpedoes);
            }
            public EnvironmentSnapshot environment() { return new EnvironmentSnapshot(DEEP_WATER, List.of(), STILL_WATER); }
            public List<SonarContact> activeSonarReturns() { return List.of(TARGET); }
            public int activeSonarCooldownTicks() { return 1; }
        };
    }

    private static SubmarineInput input(long tick, List<SonarContact> passive, List<SonarContact> active) {
        return input(tick, passive, active, DEEP_WATER);
    }

    private static void start(TerraSubmarine sub, TerrainMap terrain) {
        sub.onMatchStart(new MatchContext(MatchConfig.withDefaults(1), terrain, List.of(), STILL_WATER));
    }

    private static SubmarineInput input(long tick, List<SonarContact> passive, List<SonarContact> active, TerrainMap terrain) {
        return new SubmarineInput() {
            public long tick() { return tick; }
            public double deltaTimeSeconds() { return 0.02; }
            public SubmarineState self() {
                return new SubmarineState(Pose.at(0, 0, -100, 0), Velocity.ZERO, 0, 1000, 8);
            }
            public EnvironmentSnapshot environment() { return new EnvironmentSnapshot(terrain, List.of(), STILL_WATER); }
            public List<SonarContact> sonarContacts() { return passive; }
            public List<SonarContact> activeSonarReturns() { return active; }
            public int activeSonarCooldownTicks() { return 1; }
        };
    }

    private static final class RecordingOutput implements SubmarineOutput {
        double planes, rudder;
        int launches;
        String lastMission;
        public void setRudder(double value) { rudder = value; }
        public void setSternPlanes(double value) { planes = value; }
        public void setThrottle(double value) { }
        public void setBallast(double value) { }
        public void launchTorpedo(TorpedoLaunchCommand command) { launches++; lastMission = command.missionData(); }
    }
}
