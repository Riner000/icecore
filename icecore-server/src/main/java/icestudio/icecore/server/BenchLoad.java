package icestudio.icecore.server;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;

/**
 * Tạo tải thử có thể lặp lại: một lưới sinh vật quanh điểm spawn của world đầu tiên.
 * Sinh vật không được lưu (persistent = false). Chỉ dùng trên luồng chính.
 */
final class BenchLoad {
    static final int MAX_COUNT = 500;
    private static final int SPACING = 3;

    private static final List<Entity> SPAWNED = new ArrayList<>();

    private BenchLoad() {}

    /** @return số sinh vật đã tạo thực tế */
    static int spawn(int count, EntityType type) {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            return 0;
        }
        World world = worlds.get(0);
        Location base = world.getSpawnLocation();
        int side = (int) Math.ceil(Math.sqrt(count));
        int created = 0;
        for (int i = 0; i < count; i++) {
            int x = base.getBlockX() + (i % side - side / 2) * SPACING;
            int z = base.getBlockZ() + (i / side - side / 2) * SPACING;
            int y = world.getHighestBlockYAt(x, z) + 1;
            try {
                Entity entity = world.spawnEntity(new Location(world, x + 0.5, y, z + 0.5), type);
                entity.setPersistent(false);
                SPAWNED.add(entity);
                created++;
            } catch (RuntimeException e) {
                break; // dừng khi một lần tạo thất bại, báo số đã tạo
            }
        }
        return created;
    }

    /** @return số sinh vật đã xóa */
    static int clear() {
        int removed = 0;
        for (Entity entity : SPAWNED) {
            if (entity.isValid()) {
                entity.remove();
                removed++;
            }
        }
        SPAWNED.clear();
        return removed;
    }

    static int active() {
        int n = 0;
        for (Entity entity : SPAWNED) {
            if (entity.isValid()) {
                n++;
            }
        }
        return n;
    }
}
