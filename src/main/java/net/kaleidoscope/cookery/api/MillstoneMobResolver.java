package net.kaleidoscope.cookery.api;

import org.bukkit.entity.LivingEntity;

/** 通过 Bukkit ServicesManager 注册，在牵引上磨时解析自定义生物。 */
@FunctionalInterface
public interface MillstoneMobResolver {
    /** 返回本插件识别到的外观与年龄，或返回 null 让下一位解析器处理。 */
    MillstoneAccess.Worker resolve(LivingEntity carrier);
}
