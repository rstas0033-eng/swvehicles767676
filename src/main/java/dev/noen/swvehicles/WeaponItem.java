package dev.noen.swvehicles;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** ПКМ по своему клону - выдать ему это оружие. */
public class WeaponItem extends Item {
    public final Weapon weapon;

    public WeaponItem(Weapon weapon) {
        super(new Item.Properties().stacksTo(1));
        this.weapon = weapon;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.swvehicles.weapon.hint"));
    }
}
