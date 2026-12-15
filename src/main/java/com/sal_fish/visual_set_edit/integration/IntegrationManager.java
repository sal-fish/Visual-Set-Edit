package com.sal_fish.visual_set_edit.integration;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;

import com.sal_fish.visual_set_edit.data.SlotProviderRegistry;
import com.sal_fish.visual_set_edit.util.VseLog;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class IntegrationManager {
    private static IModIntegration curios;
    private static IModIntegration ironSpells;

    // 反射查找结果缓存：这几个查询在 tick / tooltip 渲染路径上会被反复调用，Class.forName 很贵
    private static final ConcurrentHashMap<String, Class<?>> CLASS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Field> FIELD_CACHE = new ConcurrentHashMap<>();

    private static final Class<?> CLASS_MISS = IntegrationManager.class;

    private static Class<?> findClass(String name) {
        Class<?> cached = CLASS_CACHE.get(name);
        if (cached != null) return cached == CLASS_MISS ? null : cached;
        try {
            cached = Class.forName(name);
        } catch (Exception | LinkageError e) {
            cached = CLASS_MISS;
        }
        CLASS_CACHE.put(name, cached);
        return cached == CLASS_MISS ? null : cached;
    }

    private static Method findMethod(String key, Class<?> owner, String name, Class<?>... params) {
        Method cached = METHOD_CACHE.get(key);
        if (cached != null) return cached;
        if (owner == null) return null;
        try {
            cached = owner.getMethod(name, params);
        } catch (Exception | LinkageError ignored) {
            return null;
        }
        METHOD_CACHE.put(key, cached);
        return cached;
    }

    private static Field findField(String key, Class<?> owner, String name) {
        Field cached = FIELD_CACHE.get(key);
        if (cached != null) return cached;
        if (owner == null) return null;
        try {
            cached = owner.getField(name);
        } catch (Exception | LinkageError ignored) {
            return null;
        }
        FIELD_CACHE.put(key, cached);
        return cached;
    }

    public static boolean isCuriosLoaded() { return ModList.get().isLoaded("curios"); }
    public static boolean isIronSpellsLoaded() { return ModList.get().isLoaded("irons_spellbooks"); }

    public static IModIntegration getIronSpells() {
        if (ironSpells == null && isIronSpellsLoaded()) {
            try {
                ironSpells = (IModIntegration) Class.forName("com.sal_fish.visual_set_edit.integration.IronSpellsIntegration").getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                ironSpells = new IronSpellsIntegration();
            }
        }
        return ironSpells;
    }

    public static IModIntegration getCurios() {
        if (curios == null && isCuriosLoaded()) {
            try {
                curios = (IModIntegration) Class.forName("com.sal_fish.visual_set_edit.integration.CuriosIntegration").getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                curios = new CuriosIntegration();
            }
        }
        return curios;
    }

    //联动初始化
    public static void initCompat() {
        if (isCuriosLoaded()) {
            SlotProviderRegistry.register(new CuriosSlotProvider());
        }
        if (!isIronSpellsLoaded()) return;
        try {
            Class<?> spellCompat = Class.forName("com.sal_fish.visual_set_edit.integration.SpellCompatHandler");
            spellCompat.getMethod("init").invoke(null);
        } catch (Exception | LinkageError e) {
            // 版本不匹配时这里会是 LinkageError，静默吞掉的话日志里什么都看不到
            VseLog.warnOnce("vse.spellCompatInit", "[VSE] SpellCompatHandler.init 调用失败", e);
        }
        // 套装法术注入铁魔法轮盘
        try {
            Class<?> spellWheel = Class.forName("com.sal_fish.visual_set_edit.integration.SpellWheelCompatHandler");
            spellWheel.getMethod("init").invoke(null);
        } catch (Exception | LinkageError e) {
            VseLog.warnOnce("vse.spellWheelInit", "[VSE] SpellWheelCompatHandler.init 调用失败", e);
        }
    }

    //GUI 工厂方法
    public static Screen createSpellListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        return createSpellListScreen(parent, callback, false);
    }

    public static Screen createSpellListScreen(Screen parent, Consumer<ResourceLocation> callback, boolean allOption) {
        if (!isIronSpellsLoaded()) return null;
        try {
            return (Screen) Class.forName("com.sal_fish.visual_set_edit.gui.SpellListScreen")
                    .getConstructor(Screen.class, Consumer.class, boolean.class)
                    .newInstance(parent, callback, allOption);
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    // 流派列表：按住法术等级加成的"流派"模式选用
    public static Screen createSchoolListScreen(Screen parent, Consumer<ResourceLocation> callback, boolean allOption) {
        if (!isIronSpellsLoaded()) return null;
        try {
            return (Screen) Class.forName("com.sal_fish.visual_set_edit.gui.SchoolListScreen")
                    .getConstructor(Screen.class, Consumer.class, boolean.class)
                    .newInstance(parent, callback, allOption);
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    //获取铁魔法法术的显示名称
    public static String getSpellDisplayName(String spellId) {
        if (!isIronSpellsLoaded() || spellId == null || spellId.isEmpty()) return null;
        try {
            ResourceLocation rl = ResourceLocation.tryParse(spellId);
            if (rl == null) return null;
            Class<?> spellRegistryClass = findClass("io.redspace.ironsspellbooks.api.registry.SpellRegistry");
            Field registryField = findField("issSpellRegistry", spellRegistryClass, "REGISTRY");
            if (registryField == null) return null;
            Object registry = registryField.get(null); // Registry<AbstractSpell>
            if (registry == null) return null;
            Method getMethod = findMethod("issGet:" + registry.getClass().getName(), registry.getClass(), "get", ResourceLocation.class);
            if (getMethod == null) return null;
            Object spell = getMethod.invoke(registry, rl);
            if (spell != null) {
                Method componentIdMethod = findMethod("issComponentId:" + spell.getClass().getName(), spell.getClass(), "getComponentId");
                if (componentIdMethod == null) return null;
                String componentId = (String) componentIdMethod.invoke(spell);
                return Component.translatable(componentId).getString();
            }
        } catch (Exception | LinkageError ignored) {}
        return null;
    }

    public static void cleanupCuriosSlotModifiers(LivingEntity entity) {
        if (!isCuriosLoaded()) return;
        try {
            Class<?> curiosIntegration = Class.forName("com.sal_fish.visual_set_edit.integration.CuriosIntegration");
            curiosIntegration.getMethod("cleanupSlotModifiers", LivingEntity.class)
                    .invoke(null, entity);
        } catch (Exception | LinkageError ignored) {}
    }
}