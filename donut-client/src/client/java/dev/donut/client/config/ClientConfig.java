package dev.donut.client.config;

public final class ClientConfig {
    public int schemaVersion = 1;
    public FreecamSettings freecam = new FreecamSettings();
    public AutoBuilderSettings autoBuilder = new AutoBuilderSettings();
    public ChunkFinderSettings chunkFinder = new ChunkFinderSettings();
    public LightDebugSettings lightDebug = new LightDebugSettings();
    public SoundDetectorSettings soundDetector = new SoundDetectorSettings();
    public StaffDetectorSettings staffDetector = new StaffDetectorSettings();
    public BlockEspSettings blockEsp = new BlockEspSettings();
    public AmethystSettings amethyst = new AmethystSettings();
    public CrystalAuraSettings crystalAura = new CrystalAuraSettings();
    public AutoTotemSettings autoTotem = new AutoTotemSettings();
    public FullbrightSettings fullbright = new FullbrightSettings();
    public FlySettings fly = new FlySettings();
    public ProgressBarSettings progressBar = new ProgressBarSettings();
    public NameHiderSettings nameHider = new NameHiderSettings();
    public HotbarSettings hotbar = new HotbarSettings();
    public PerfSettings perf = new PerfSettings();
    public java.util.Map<String, ModuleState> moduleStates = new java.util.LinkedHashMap<>();
    public int accentColor = 0xFF8C1A;
    public ClickGuiStyle clickGuiStyle = new ClickGuiStyle();
    public boolean clickGuiParticles = true;
    public boolean showHud = true;


    public void sanitize() {
        if (moduleStates == null) moduleStates = new java.util.LinkedHashMap<>();
        moduleStates.values().forEach(ModuleState::sanitize);
        if (clickGuiStyle == null) clickGuiStyle = new ClickGuiStyle();
        clickGuiStyle.sanitize();
        if (freecam == null) freecam = new FreecamSettings();
        if (autoBuilder == null) autoBuilder = new AutoBuilderSettings();
        if (chunkFinder == null) chunkFinder = new ChunkFinderSettings();
        if (amethyst == null) amethyst = new AmethystSettings();
        if (crystalAura == null) crystalAura = new CrystalAuraSettings();
        crystalAura.sanitize();
        if (autoTotem == null) autoTotem = new AutoTotemSettings();
        autoTotem.sanitize();
        if (fullbright == null) fullbright = new FullbrightSettings();
        if (fly == null) fly = new FlySettings();
        if (progressBar == null) progressBar = new ProgressBarSettings();
        if (nameHider == null) nameHider = new NameHiderSettings();
        if (hotbar == null) hotbar = new HotbarSettings();
        if (perf == null) perf = new PerfSettings();
        if (schemaVersion < 2) {
            // Adaptive render distance shipped on by default and re-culls the whole view per
            // step, which reads as chunks reloading. Saved configs get the new opt-in default.
            perf.adaptiveRenderDistance = false;
            schemaVersion = 2;
        }
        if (schemaVersion < 3) {
            // Crystal Aura now acts every tick; saved 3-tick delays would keep it slow.
            crystalAura.placeDelay = 0;
            crystalAura.breakDelay = 0;
            schemaVersion = 3;
        }
        freecam.sanitize();
        autoBuilder.sanitize();
        chunkFinder.sanitize();
        amethyst.sanitize();
        if (lightDebug == null) lightDebug = new LightDebugSettings();
        lightDebug.sanitize();
        if (soundDetector == null) soundDetector = new SoundDetectorSettings();
        soundDetector.sanitize();
        if (staffDetector == null) staffDetector = new StaffDetectorSettings();
        staffDetector.sanitize();
        if (blockEsp == null) blockEsp = new BlockEspSettings();
        blockEsp.sanitize();
        progressBar.sanitize();
        hotbar.sanitize();
        perf.sanitize();
        accentColor &= 0xFFFFFF;
    }
}
