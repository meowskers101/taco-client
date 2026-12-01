package dev.donut.client.config;

/** Crystal Aura: hits the target, then places and detonates end crystals beside them. */
public final class CrystalAuraSettings {
    /** On from the moment the game loads: no key to hold and nothing to arm, like an auto-PvP
     * section. The module key and the panic button still switch it off. */
    public transient boolean enabled = true;
    public boolean favorite;
    /** Radius in blocks that a target player is searched for in. */
    public int range = 6;
    /** Ticks between two placements and between two breaks. Zero acts every tick. */
    public int placeDelay = 0;
    public int breakDelay = 0;
    /** Damage the blast has to do to the target before a base is worth using. */
    public double minTargetDamage = 6.0;
    /** Damage a crystal may do to us; a totem in the offhand overrides every safety limit. */
    public double maxSelfDamage = 20.0;
    /** Extra damage the target must take over us before a crystal is worth it. */
    public double selfMargin = 0.0;
    /** Score placements against where the target will be, not only where they are. */
    public boolean predict = true;
    /** Ticks of movement to extrapolate when scoring. */
    public int predictTicks = 1;
    /** Keep pressure on a low-health target even when only weak crystals are available. */
    public boolean facePlace = true;
    /** Target health below which face placing starts. */
    public int facePlaceHp = 8;
    /** Melee the target with the held weapon before working crystals. */
    public boolean melee = true;
    /** Skip placements and detonations that would cost more than they deal. */
    public boolean safeMode = true;
    /** Hit points below which a detonation needs a totem in the offhand. */
    public int minHealth = 6;
    /** Prefer a base on the player's own feet level, the closest one to them. */
    public boolean feetLevel = true;
    /** Place obsidian when no reachable obsidian or bedrock is available. */
    public boolean placeObsidian = true;
    /** Hold one look angle instead of snapping the view to every crystal and target. */
    public boolean steadyAim = true;
    /** Walk to the target when it is out of crystal reach, instead of standing still. */
    public boolean chase = true;
    /** How far away a target may be for the walk to start. A blast can throw one far, so this is
     * wide enough to walk back into the fight instead of standing where the explosion left us. */
    public int chaseRange = 32;
    /** Throw an ender pearl toward the target once it is out of crystal range. */
    public boolean pearl = true;
    /** How far away a target may be for a pearl chase to start. */
    public int pearlRange = 32;

    public void sanitize() {
        range = Math.clamp(range, 2, 10);
        placeDelay = Math.clamp(placeDelay, 0, 20);
        breakDelay = Math.clamp(breakDelay, 0, 20);
        minTargetDamage = Math.clamp(minTargetDamage, 0.0, 20.0);
        maxSelfDamage = Math.clamp(maxSelfDamage, 0.0, 20.0);
        selfMargin = Math.clamp(selfMargin, 0.0, 10.0);
        predictTicks = Math.clamp(predictTicks, 0, 4);
        facePlaceHp = Math.clamp(facePlaceHp, 1, 20);
        minHealth = Math.clamp(minHealth, 0, 20);
        chaseRange = Math.clamp(chaseRange, 4, 48);
        pearlRange = Math.clamp(pearlRange, 10, 64);
    }
}
