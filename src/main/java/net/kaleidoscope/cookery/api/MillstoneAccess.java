package net.kaleidoscope.cookery.api;

import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import java.util.Objects;

/** 在 Bukkit ServicesManager 中提供的石磨动物接口。所有调用应在服务器线程执行。 */
public interface MillstoneAccess {
    /** 检查实体类型是否在石磨配置允许的范围内。 */
    default boolean canPull(EntityType type) {
        return canPull(new Worker(type, false));
    }

    /** 检查已解析的动物外观和年龄是否能上磨。 */
    boolean canPull(Worker worker);

    /** 为已加载的石磨套上指定的虚拟动物，保持磨杆角度。调用方负责自己的道具、权限和费用。 */
    default Attachment attach(Entity furniture, EntityType type) {
        return attach(furniture, new Worker(type, false));
    }

    /** 套上已解析的动物。年龄在绑定时确定，区块卸载后仍保持。 */
    Attachment attach(Entity furniture, Worker worker);

    public record Worker(EntityType type, boolean baby) {
        public Worker {
            Objects.requireNonNull(type, "type");
        }
    }

    enum Attachment {
        ATTACHED,
        NOT_A_LOADED_MILLSTONE,
        DISALLOWED_TYPE,
        BABY_DISABLED,
        ALREADY_ATTACHED,
        BLOCKED
    }
}
