package net.kaleidoscope.cookery.api;

import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import java.util.Objects;

/** 在 Bukkit ServicesManager 中提供的石磨动物接口。所有调用应在服务器线程执行。 */
public interface MillstoneAccess {
    /** 检查已解析的动物外观和年龄是否能上磨。 */
    boolean canPull(Worker worker);

    /** 套上已解析的动物并保持磨杆角度。调用方负责权限、道具与费用。 */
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
