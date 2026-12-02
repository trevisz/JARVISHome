package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.model.ForceField;
import net.minecraft.entity.Entity;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public final class ClientFieldCache {
    private static final Map<String, ForceField> FIELDS = new HashMap<String, ForceField>();

    private ClientFieldCache() { }

    public static synchronized void put(ForceField field) { FIELDS.put(field.id, field); }

    public static synchronized ForceField atController(int dimension, int x, int y, int z) {
        for (ForceField field : FIELDS.values()) if (field.dimension == dimension && field.isForController(x, y, z, dimension)) return field;
        return null;
    }

    public static synchronized ForceField surfaceField(int dimension, int x, int y, int z) {
        for (ForceField field : FIELDS.values()) {
            if (field.active && field.dimension == dimension && field.isSurfaceCell(x, y, z)) return field;
        }
        return null;
    }

    public static synchronized ForceField blockingField(int dimension, int x, int y, int z, Entity entity) {
        for (ForceField field : FIELDS.values()) {
            if (field.active && field.dimension == dimension && field.isSurfaceCell(x, y, z) && field.blocks(entity)) return field;
        }
        return null;
    }

    public static synchronized Collection<ForceField> all() {
        return new java.util.ArrayList<ForceField>(FIELDS.values());
    }
}
