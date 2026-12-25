package se.hirt.searobots.terra61;

import se.hirt.searobots.api.*;

/** A hunter which turns its sensors into a bounded, short-lived firing estimate. */
public final class TerraSubmarine implements SubmarineController {
    private SonarTrack track = new SonarTrack(15);
    private BattleArea battleArea;
    private long lastShot = -10000;
    private long warningTick = -10000;
    private double evasiveDepth;
    private int shots;
    private double depth = -100;

    @Override public String name() { return "Terra 6.1"; }
    @Override public String shortName() { return "T6"; }
    @Override public TorpedoController createTorpedoController() { return new TerraTorpedo(); }
    @Override public void onMatchStart(MatchContext context) {
        track = new SonarTrack(15);
        battleArea = context.config().battleArea();
        lastShot = -10000;
        warningTick = -10000;
        evasiveDepth = -100;
        shots = 0;
        depth = -100;
    }

    @Override public void onTick(SubmarineInput in, SubmarineOutput out) {
        var pos = in.self().pose().position();
        SonarContact enemy = null, threat = null;
        for (var c : in.sonarContacts()) {
            if (c.classification() == SonarContact.Classification.TORPEDO) {
                if (threat == null || c.signalExcess() > threat.signalExcess()) threat = c;
            } else if (c.classification() != SonarContact.Classification.SURFACE_SHIP &&
                    (enemy == null || c.signalExcess() > enemy.signalExcess())) enemy = c;
        }
        for (var c : in.activeSonarReturns()) {
            if (c.classification() == SonarContact.Classification.SUBMARINE || c.classification() == SonarContact.Classification.UNKNOWN) {
                if (enemy == null || !enemy.isActive() || c.range() < enemy.range()) enemy = c;
            }
        }
        if (enemy != null && Double.isFinite(enemy.estimatedDepth())) depth = enemy.estimatedDepth();
        // Passive TMA range can have kilometre-scale bias. Preserve the active fix
        // between pings instead of allowing a weak passive range to replace it.
        var estimate = track.update(pos, enemy != null && enemy.isActive() ? enemy : null, in.deltaTimeSeconds()).orElse(null);
        // Publish a bounded, low-rate estimate for post-match tracking diagnostics.
        if (estimate != null && estimate.secondsSinceFix() < 60 && in.tick() % 250 == 0) {
            double alive = Math.max(0, 1 - estimate.secondsSinceContact() / 60);
            out.publishContactEstimate(estimate.toContactEstimate(alive, "track"));
        }
        double course = Math.atan2(-pos.x(), -pos.y());
        if (enemy != null) course = enemy.bearing();
        else if (estimate != null && estimate.secondsSinceContact() < 90)
            course = Math.atan2(estimate.x() - pos.x(), estimate.y() - pos.y());

        // Before our first launch, a classified torpedo cannot be one of ours.
        // Hold a vertical maneuver across intermittent sonar detections.
        if (shots == 0 && threat != null && threat.signalExcess() > 8) {
            if (in.tick() - warningTick >= 500) {
                double floor = in.environment().terrain().elevationAt(pos.x(), pos.y());
                evasiveDepth = floor < -300 && pos.z() > -150 ? -220 : -25;
            }
            warningTick = in.tick();
        }
        // Sprint across the incoming bearing; prioritize staying alive over tube alignment.
        if (threat != null && threat.signalExcess() > 0) {
            double a = threat.bearing() + Math.PI / 2;
            double b = threat.bearing() - Math.PI / 2;
            course = Math.abs(angle(a - in.self().pose().heading())) < Math.abs(angle(b - in.self().pose().heading())) ? a : b;
        }
        if (enemy != null && in.activeSonarCooldownTicks() == 0) out.activeSonarPing();
        if (enemy == null && in.tick() % 3000 == 0 && in.activeSonarCooldownTicks() == 0) out.activeSonarPing();

        if (estimate != null && estimate.secondsSinceFix() < 12 && in.self().torpedoesRemaining() > 0 && in.tick() - lastShot > (shots % 2 == 1 ? 100 : 1000)) {
            double dx = estimate.x() - pos.x(), dy = estimate.y() - pos.y();
            double range = Math.hypot(dx, dy), bearing = Math.atan2(dx, dy);
            // Save weapons until the torpedo can reach a target that turns away.
            if (range < 2500 && range > 400 && Math.abs(angle(bearing - in.self().pose().heading())) < 0.35) {
                String mission = estimate.x() + "," + estimate.y() + "," + depth;
                // The first weapon seeks a close hit; the second trades some blast
                // damage for a wider chance of finishing an evasive target.
                double fuseRadius = shots % 2 == 0 ? 5 : 15;
                out.launchTorpedo(new TorpedoLaunchCommand(bearing, 0, fuseRadius, mission));
                lastShot = in.tick();
                shots++;
            }
        }
        // Retain a margin from the boundary after all weapons have been used.
        if (in.self().torpedoesRemaining() == 0 && battleArea != null) {
            var v = in.groundVelocity();
            double projected = battleArea.distanceToBoundary(pos.x() + v.x() * 50, pos.y() + v.y() * 50);
            if (projected < 1200) course = Math.atan2(-pos.x(), -pos.y());
        }
        // Look ahead for seabed and steer away from the steepest obstruction.
        var terrain = in.environment().terrain();
        double desiredDepth = -100;
        double worst = -10000;
        for (int d = 100; d <= 1200; d += 100) {
            double floor = terrain.elevationAt(pos.x() + Math.sin(course) * d, pos.y() + Math.cos(course) * d);
            worst = Math.max(worst, floor);
        }
        if (worst > -75) {
            double left = 0, right = 0;
            for (int d = 200; d <= 1000; d += 200) {
                left += terrain.elevationAt(pos.x() + Math.sin(course - 0.8) * d, pos.y() + Math.cos(course - 0.8) * d);
                right += terrain.elevationAt(pos.x() + Math.sin(course + 0.8) * d, pos.y() + Math.cos(course + 0.8) * d);
            }
            course += left < right ? -0.8 : 0.8;
        }
        if (in.tick() - warningTick < 500) desiredDepth = evasiveDepth;
        desiredDepth = Math.min(-25, Math.max(desiredDepth, worst + 75));
        double headingError = angle(course - in.self().pose().heading());
        out.setRudder(Math.clamp(headingError * 2 - in.self().velocity().angular().z() * 3, -1, 1));
        double pitchTarget = Math.clamp((desiredDepth - pos.z()) * 0.008, -0.20, 0.20);
        out.setSternPlanes(Math.clamp((pitchTarget - in.self().pose().pitch()) * 5, -1, 1));
        out.setBallast(0.5);
        out.setEngineClutch(true);
        out.setThrottle(threat != null ? 1 : 0.75);
        out.setStatus(threat != null ? "EVADE" : enemy != null ? "HUNT" : "SEARCH");
    }

    static double angle(double a) { return Math.atan2(Math.sin(a), Math.cos(a)); }
}
