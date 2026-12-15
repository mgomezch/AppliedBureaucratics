package com.gtnewhorizons.appliedbureaucratics.mixins;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

/// Mixins into other mods. See Note [Contracted mobs are held by mixins], and
/// Note [BiblioCraft seats pull in named mobs].
@LateMixin
public class LateMixins implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.appliedbureaucratics.late.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        final List<String> mixins = new ArrayList<>();
        if (loadedMods.contains("BiblioCraft")) {
            mixins.add("MixinTileEntitySeat_Workers");
        }
        return mixins;
    }
}
