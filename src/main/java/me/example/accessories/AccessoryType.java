package me.example.accessories;

import org.bukkit.Material;

public enum AccessoryType {
    RING("Ring", Material.GOLD_NUGGET),
    CAPE("Cape", Material.PHANTOM_MEMBRANE),
    NECKLACE("Necklace", Material.HEART_OF_THE_SEA),
    BRACELET("Bracelet", Material.IRON_NUGGET);

    final String label;
    final Material material;

    AccessoryType(String label, Material material) {
        this.label = label;
        this.material = material;
    }
}
