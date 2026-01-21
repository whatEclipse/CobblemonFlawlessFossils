package net.whateclipse.cobblemonflawlessfossils.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;

@Mixin(targets = "com.cobblemon.mod.common.block.multiblock.FossilMultiblockStructure")
public abstract class FossilMachineBlockEntityMixin {

    @Shadow(remap = false)
    private int timeRemaining;

    @Shadow(remap = false)
    private List<ItemStack> fossilInventory;

    @Shadow(remap = false)
    public abstract List<ItemStack> getFossilInventory();

    @Shadow(remap = false)
    public abstract BlockPos getTankBasePos();

    @Shadow(remap = false)
    public abstract void updateFossilType(Level level);

    @Shadow(remap = false)
    public abstract void stopMachine(Level level);

    @Shadow(remap = false)
    public abstract void startMachine(Level level);

    @Shadow(remap = false)
    private com.cobblemon.mod.common.api.fossil.Fossil resultingFossil;

    @Shadow(remap = false)
    private int organicMaterialInside;

    private static final Random RANDOM = new Random();

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private void flw$tick(Level level, CallbackInfo ci) {
        if (level.isClientSide) {
            return;
        }

        if (this.timeRemaining == 1) {

            if (this.resultingFossil != null) {
                ci.cancel();
                return;
            }

            List<ItemStack> inventory = this.getFossilInventory();
            if (inventory.isEmpty())
                return;

            ItemStack inputStack = inventory.get(0);
            String itemId = BuiltInRegistries.ITEM.getKey(inputStack.getItem()).toString();

            if (itemId.contains("fossil")) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, remap = false)
    private void flw$useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> cir) {
        if (level.isClientSide) {
            return;
        }

        if (this.timeRemaining <= 1) {
            List<ItemStack> inventory = this.getFossilInventory();
            if (inventory.isEmpty() && this.resultingFossil == null)
                return;

            Pokemon pokemon = null;
            ItemStack inputStack = null;

            if (!inventory.isEmpty()) {
                inputStack = inventory.get(0);
                pokemon = createCustomFossilPokemon(inputStack);
            }

            if (pokemon == null && this.resultingFossil != null) {
                pokemon = this.resultingFossil.getResult().create();
            }

            if (pokemon != null) {
                BlockPos tankPos = this.getTankBasePos();
                pokemon.sendOut((ServerLevel) level,
                        new Vec3(tankPos.getX() + 0.5, tankPos.getY() + 1.0,
                                tankPos.getZ() + 0.5),
                        null,
                        entity -> kotlin.Unit.INSTANCE);

                if (inputStack != null) {
                    inputStack.shrink(1);
                }

                this.stopMachine(level);
                // FORCE RESET STATE
                this.timeRemaining = 0;
                this.resultingFossil = null;
                if (this.fossilInventory != null) {
                    this.fossilInventory.clear();
                }

                cir.setReturnValue(InteractionResult.SUCCESS);
                cir.cancel();
            }
        }
    }

    @Inject(method = "insertFossil", at = @At("HEAD"), cancellable = true, remap = false)
    public void flw$insertFossil(ItemStack stack, Level level, CallbackInfoReturnable<Boolean> cir) {

        if (this.organicMaterialInside > 0 && this.timeRemaining == 0 && this.getFossilInventory().isEmpty()) {
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();

            if (itemId.contains("fossil")) {
                this.getFossilInventory().add(stack.split(1));
                this.updateFossilType(level);
                this.startMachine(level); // FIX: Ensure machine starts and sets timeRemaining
                // Safety: if startMachine didn't set time (e.g. mapping issue), set it manually
                if (this.timeRemaining <= 0) {
                    this.timeRemaining = 18000;
                }
                cir.setReturnValue(true);
            }
        }
    }

    private static List<Species> ALL_BASE_SPECIES = null;

    private static List<Species> getBaseFormSpecies() {
        if (ALL_BASE_SPECIES != null && !ALL_BASE_SPECIES.isEmpty()) {
            return ALL_BASE_SPECIES;
        }

        List<Species> list = new ArrayList<>();
        try {
            Class<?> registryClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object source = null;
            java.lang.reflect.Method method = null;

            // Try getImplemented bridge first
            try {
                method = registryClass.getMethod("getImplemented");
            } catch (Exception e) {
                // Try INSTANCE.getImplemented
                java.lang.reflect.Field instanceField = registryClass.getField("INSTANCE");
                source = instanceField.get(null);
                method = registryClass.getMethod("getImplemented");
            }

            Object result = method.invoke(source);
            if (result instanceof java.util.Collection) {
                for (Object o : (java.util.Collection<?>) result) {
                    Species s = (Species) o;
                    if (s.getPreEvolution() == null && s.getImplemented()) {
                        list.add(s);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (list.isEmpty()) {
            // Fallback to getSpecies
            try {
                Class<?> registryClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
                java.lang.reflect.Method method = registryClass.getMethod("getSpecies");
                Object result = method.invoke(null);
                if (result instanceof java.util.Collection) {
                    for (Object o : (java.util.Collection<?>) result) {
                        Species s = (Species) o;
                        if (s.getPreEvolution() == null && s.getImplemented()) {
                            list.add(s);
                        }
                    }
                }
            } catch (Exception e) {
            }
        }

        if (!list.isEmpty()) {
            ALL_BASE_SPECIES = list;
        }
        return list;
    }

    private static Species getRandomBaseSpecies() {
        List<Species> base = getBaseFormSpecies();
        if (base.isEmpty()) {
            // Live random fallback
            try {
                Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
                java.lang.reflect.Method randomMethod = speciesClass.getMethod("random");
                for (int i = 0; i < 50; i++) {
                    Species s = (Species) randomMethod.invoke(null);
                    if (s != null && s.getPreEvolution() == null && s.getImplemented()) {
                        return s;
                    }
                }
            } catch (Exception e) {
            }
            // Final fallback
            try {
                Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
                java.lang.reflect.Method getByNameMethod = speciesClass.getMethod("getByName", String.class);
                return (Species) getByNameMethod.invoke(null, "omanyte");
            } catch (Exception e) {
                return null;
            }
        }
        return base.get(RANDOM.nextInt(base.size()));
    }

    private static Pokemon createCustomFossilPokemon(ItemStack fossilItem) {
        if (fossilItem == null || fossilItem.isEmpty()) {
            return null;
        }

        String itemId = BuiltInRegistries.ITEM.getKey(fossilItem.getItem()).toString();
        if (!itemId.contains("cobblemonff") && !itemId.contains("fossil")) {
            return null;
        }

        Species randomSpecies = getRandomBaseSpecies();
        if (randomSpecies == null)
            return null;

        String speciesName = randomSpecies.getName().toLowerCase();
        PokemonProperties properties = null;

        if (itemId.contains("generic_fossil")) {
            properties = PokemonProperties.Companion.parse(speciesName);
        } else if (itemId.contains("shiny_fossil")) {
            properties = PokemonProperties.Companion.parse(speciesName + " shiny=yes");
        } else if (itemId.contains("perfect_fossil")) {
            properties = PokemonProperties.Companion.parse(speciesName);
        }

        if (properties == null) {
            return null;
        }

        Pokemon pokemon = properties.create();
        if (pokemon == null)
            return null;

        // Apply critical properties explicitly to bypass any property parsing issues
        if (itemId.contains("shiny_fossil")) {
            pokemon.setShiny(true);
        }

        if (itemId.contains("perfect_fossil")) {
            pokemon.getIvs().set(Stats.HP, 31);
            pokemon.getIvs().set(Stats.ATTACK, 31);
            pokemon.getIvs().set(Stats.DEFENCE, 31);
            pokemon.getIvs().set(Stats.SPECIAL_ATTACK, 31);
            pokemon.getIvs().set(Stats.SPECIAL_DEFENCE, 31);
            pokemon.getIvs().set(Stats.SPEED, 31);
        }

        return pokemon;
    }
}
