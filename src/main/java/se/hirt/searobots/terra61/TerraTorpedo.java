package se.hirt.searobots.terra61;

import se.hirt.searobots.api.*;

/** Guides initially to the launch fix, then homes on contacts near that prediction. */
public final class TerraTorpedo implements TorpedoController {
    private double x, y, z;
    private Vec3 launch;
    private long lastFix;

    @Override public void onLaunch(TorpedoLaunchContext ctx) {
        launch = ctx.launchPosition();
        String[] parts = ctx.missionData().split(",");
        if (parts.length == 3) {
            try { x = Double.parseDouble(parts[0]); y = Double.parseDouble(parts[1]); z = Double.parseDouble(parts[2]); }
            catch (NumberFormatException e) { x = launch.x(); y = launch.y(); z = launch.z(); }
        } else { x = launch.x(); y = launch.y(); z = launch.z(); }
    }

    @Override public void onTick(TorpedoInput in, TorpedoOutput out) {
        var p = in.self().position();
        double expected = Math.atan2(x - p.x(), y - p.y());
        SonarContact best = null;
        double score = -Double.MAX_VALUE;
        boolean clearOfLauncher = Math.hypot(p.x() - launch.x(), p.y() - launch.y()) > 350;
        for (var c : in.activeSonarReturns()) {
            if (!clearOfLauncher) continue;
            if (c.classification() == SonarContact.Classification.TORPEDO || c.classification() == SonarContact.Classification.SURFACE_SHIP) continue;
            double candidate = c.signalExcess() - 25 * Math.abs(TerraSubmarine.angle(c.bearing() - expected));
            if (candidate > score) { score = candidate; best = c; }
        }
        for (var c : in.sonarContacts()) {
            if (!clearOfLauncher) continue;
            if (c.classification() == SonarContact.Classification.TORPEDO || c.classification() == SonarContact.Classification.SURFACE_SHIP) continue;
            double candidate = c.signalExcess() - 25 * Math.abs(TerraSubmarine.angle(c.bearing() - expected)) - 10;
            if (candidate > score) { score = candidate; best = c; }
        }
        if (clearOfLauncher && in.activeSonarCooldownTicks() == 0 && (Math.hypot(x-p.x(), y-p.y()) < 2500 || in.tick() - lastFix > 250)) out.activeSonarPing();
        if (best != null && Math.abs(TerraSubmarine.angle(best.bearing() - expected)) < 1.2) {
            if (best.isActive() && best.range() > 0) {
                double horizontal = best.range();
                if (Double.isFinite(best.estimatedDepth())) {
                    z = best.estimatedDepth();
                    horizontal = Math.sqrt(Math.max(0, best.range()*best.range() - (z-p.z())*(z-p.z())));
                }
                x = p.x() + horizontal * Math.sin(best.bearing());
                y = p.y() + horizontal * Math.cos(best.bearing());
                lastFix = in.tick();
            } else {
                double distance = Math.max(100, Math.hypot(x-p.x(), y-p.y()));
                x = p.x() + distance * Math.sin(best.bearing());
                y = p.y() + distance * Math.cos(best.bearing());
            }
        }
        double horizontal = Math.hypot(x-p.x(), y-p.y());
        double bearing = Math.atan2(x-p.x(), y-p.y());
        double pitch = Math.atan2(z-p.z(), Math.max(1, horizontal));
        out.setThrottle(1);
        out.setRudder(Math.clamp(TerraSubmarine.angle(bearing-in.self().heading()) * 3, -1, 1));
        out.setSternPlanes(Math.clamp((pitch-in.self().pitch()) * 4, -1, 1));
        out.publishTarget(x, y, z);
    }
}
