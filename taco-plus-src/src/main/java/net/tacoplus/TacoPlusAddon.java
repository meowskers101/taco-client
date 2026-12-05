package net.tacoplus;

import java.util.List;
import net.taco.client.addon.TacoAddon;
import net.taco.client.module.ClientModule;
import net.taco.client.module.ModuleCategory;
import net.taco.client.module.ModuleProvider;
import net.taco.client.module.ModuleRegistry;
import net.tacoplus.module.AntiAfkModule;
import net.tacoplus.module.AutoArmorModule;
import net.tacoplus.module.AutoFishModule;
import net.tacoplus.module.AutoLogModule;
import net.tacoplus.module.AutoRespawnModule;
import net.tacoplus.module.BlinkModule;
import net.tacoplus.module.ChestStealerModule;
import net.tacoplus.module.FastPlaceModule;
import net.tacoplus.module.InvMoveModule;
import net.tacoplus.module.NukerModule;
import net.tacoplus.module.PerformancePlusModule;
import net.tacoplus.module.ScaffoldModule;
import net.tacoplus.module.StepModule;
import net.tacoplus.module.VelocityModule;
import net.tacoplus.path.PathfinderModule;

public final class TacoPlusAddon extends TacoAddon {
    public static ModuleCategory PLUS;

    @Override
    public void onRegisterCategories() {
        PLUS = ModuleCategory.register("TACO_PLUS", "Taco+", ModuleCategory.Icon.ANKH);
    }

    @Override
    public void onInitialize() {
        ModuleRegistry.registerProvider(new ModuleProvider() {
            @Override
            public String id() {
                return "tacoplus";
            }

            @Override
            public List<ClientModule> createModules() {
                return List.of(
                    new PathfinderModule(),
                    new ScaffoldModule(),
                    new NukerModule(),
                    new AutoArmorModule(),
                    new ChestStealerModule(),
                    new AutoFishModule(),
                    new AutoRespawnModule(),
                    new VelocityModule(),
                    new StepModule(),
                    new FastPlaceModule(),
                    new BlinkModule(),
                    new AntiAfkModule(),
                    new InvMoveModule(),
                    new AutoLogModule(),
                    new PerformancePlusModule()
                );
            }
        });
    }

    @Override
    public String getPackage() {
        return "net.tacoplus";
    }
}
