package dev.waterbucket.liminal.generation;

import java.util.List;
import java.util.Set;

/** Cart route along the back of the public wing. The short end returns stay clear at both corners. */
public record ServiceCorridor(OfficeArchitecture.Hall hall, int repair, int alcove, boolean serviceDeck) implements RoomAssembly {
    public static ServiceCorridor plan(FloorPlan floor) {
        var hall = floor.architecture().halls().get(1);
        int span = hall.right() - hall.left() - 24;
        return new ServiceCorridor(hall, floor.seed() % 3 == 0
                ? hall.left()+12 + Math.floorMod(floor.seed(), span) : -1, hall.left()+16+12*Math.floorMod(floor.seed(), 3),
                floor.architecture().revision() >= OfficeArchitecture.PRINT_SERVICES_VERSION);
    }

    @Override
    public void shell(Blueprint layout, Set<Layer> layers) {
        for (int x = hall.left(); x <= hall.right(); x++) {
            int module = (x-hall.left()) % 12;
            boolean post = module == 2;
            for (int z = hall.north(); z <= hall.south(); z++) {
                if (layers.contains(Layer.MATERIALS)) {
                    boolean patch = layers.contains(Layer.HISTORY) && x >= repair && x < repair+3;
                    Surface deck = serviceDeck ? Surface.SWITCH_SLAB : Surface.VINYL;
                    if (serviceDeck && post && z == hall.north()) deck = Surface.METAL_GRID;
                    layout.set(x, 0, z, patch ? Surface.POLISHED_CONCRETE : deck);
                    layout.set(x, 4, z, post ? Surface.SWITCH_FRAME : Surface.CONCRETE_CEILING);
                }
                if (layers.contains(Layer.ARCHITECTURE) && post && z == hall.north() && x > hall.left()+2 && x < hall.right()-2) {
                    // Short haunches leave a two-cell route for tall residents and wheeled carts.
                    layout.set(x, 3, z, Surface.SWITCH_FRAME);
                }
            }
            boolean recess = x >= alcove-1 && x <= alcove+3;
            if (recess) {
                int rear = hall.north()-3;
                for (int z = rear; z < hall.north(); z++) {
                    if (layers.contains(Layer.MATERIALS)) {
                        layout.set(x, 0, z, Surface.POLISHED_CONCRETE);
                        layout.set(x, 4, z, Surface.CONCRETE_CEILING);
                    }
                    if (layers.contains(Layer.ARCHITECTURE)) {
                        boolean side = x < alcove || x > alcove+2;
                        for (int y = 1; y <= 3; y++) {
                            Surface material = side ? Surface.SWITCH_FRAME : z == rear ? Surface.BLOCKWORK
                                    : y == 3 ? Surface.CONCRETE_CEILING : Surface.AIR;
                            layout.set(x, y, z, material);
                        }
                    }
                }
                // Cut the existing skirting back across the opening.
                if (x >= alcove && x <= alcove+2 && layers.contains(Layer.ARCHITECTURE))
                    layout.set(x, 1, hall.north(), Surface.AIR);
                if (x == alcove && layers.contains(Layer.FURNISHING))
                    layout.set(x, 1, rear+1, Surface.CLEANING_CART, Facing.SOUTH);
            }
            if (!layers.contains(Layer.ARCHITECTURE)) continue;
            for (int y = 1; y <= 3; y++) {
                Surface finish = post ? Surface.SWITCH_FRAME : y == 1 ? Surface.PAINTED_CONCRETE : Surface.BLOCKWORK;
                boolean grille = layers.contains(Layer.INFRASTRUCTURE) && y == 3 && (module == 7 || module == 8);
                if (!recess) layout.set(x, y, hall.north()-1, grille ? Surface.AIR_HANDLER : finish);
                if (x > hall.left()+2 && x < hall.right()-2) layout.set(x, y, hall.south()+1, finish);
            }
        }
    }

    @Override
    public void install(List<OfficeFixtures> fixtures, Set<Layer> layers) {
        // Fixed equipment only. Troffers are installed by MeridianArchitecture.
    }
}
