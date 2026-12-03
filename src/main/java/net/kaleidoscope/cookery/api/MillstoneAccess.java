package net.kaleidoscope.cookery.api;

import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

/** 在 Bukkit ServicesManager 中提供的石磨动物接口。所有调用应在服务器线程执行。 */
public interface MillstoneAccess {
    /** 检查实体类型是否在石磨配置允许的范围内。 */
    boolean canPull(EntityType type);

    /** 为已加载的石磨套上指定的虚拟动物，保持磨杆角度。调用方负责自己的道具、权限和费用。 */
    Attachment attach(Entity furniture, EntityType type);

    enum Attachment {
        ATTACHED,
        NOT_A_LOADED_MILLSTONE,
        DISALLOWED_TYPE,
        ALREADY_ATTACHED,
        BLOCKED
    }
}
