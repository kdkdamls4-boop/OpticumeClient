package dev.opticumeclient.tests;

import dev.opticumeclient.client.gui.ModuleGridFilterCache;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ModuleGridFilterCacheTest {
    private static final class DummyModule extends Module {
        DummyModule(String name, Category cat, int keyBind) {
            super(name, "Test module", cat, keyBind);
        }
    }

    private ModuleGridFilterCacheTest() {
    }

    public static void runAll() {
        TestSupport.test("ModuleGridFilterCache reuses cached list and invalidates only on dirty state changes", () -> {
            ModuleGridFilterCache cache = new ModuleGridFilterCache();
            List<Module> all = new ArrayList<>();
            Module mZeta = new DummyModule("Zeta", Category.COMBAT, 0);
            Module mAlpha = new DummyModule("Alpha", Category.MOVEMENT, 65);
            Module mBeta = new DummyModule("Beta", Category.COMBAT, 66);
            all.add(mZeta);
            all.add(mAlpha);
            all.add(mBeta);

            Set<String> favs = new HashSet<>();
            favs.add("Zeta");
            long favVer = 1L;
            long bindVer = Module.getKeyBindVersion();

            // 1. ALL_MODULES sorts alphabetically
            List<Module> res1 = cache.getFiltered(all, ModuleGridFilterCache.Scope.ALL_MODULES, Category.COMBAT, false, favs, favVer, bindVer);
            TestSupport.assertEquals(3, res1.size(), "all 3 modules");
            TestSupport.assertEquals("Alpha", res1.get(0).getName(), "sorted 0");
            TestSupport.assertEquals("Beta", res1.get(1).getName(), "sorted 1");
            TestSupport.assertEquals("Zeta", res1.get(2).getName(), "sorted 2");
            TestSupport.assertEquals(1, cache.getRecomputeCount(), "recompute count = 1");

            // 2. Repeated query with same parameters -> cache hit (recomputeCount stays 1)
            List<Module> res2 = cache.getFiltered(all, ModuleGridFilterCache.Scope.ALL_MODULES, Category.COMBAT, false, favs, favVer, bindVer);
            TestSupport.assertEquals(res1, res2, "same cached contents");
            TestSupport.assertEquals(1, cache.getRecomputeCount(), "cache hit does not recompute");

            // 3. Favorites version bump does NOT invalidate ALL_MODULES cache
            favVer++;
            cache.getFiltered(all, ModuleGridFilterCache.Scope.ALL_MODULES, Category.COMBAT, false, favs, favVer, bindVer);
            TestSupport.assertEquals(1, cache.getRecomputeCount(), "ALL_MODULES ignores favoritesVersion");

            // 4. Keybind change does NOT invalidate when boundOnly == false
            mZeta.setKeyBind(67);
            long bindVer2 = Module.getKeyBindVersion();
            TestSupport.assertTrue(bindVer2 > bindVer, "Module.setKeyBind increments KEY_BIND_VERSION");
            cache.getFiltered(all, ModuleGridFilterCache.Scope.ALL_MODULES, Category.COMBAT, false, favs, favVer, bindVer2);
            TestSupport.assertEquals(1, cache.getRecomputeCount(), "boundOnly=false ignores bindVersion");

            // 5. boundOnly == true filters unbound and invalidates when keyBind changes
            mZeta.setKeyBind(0);
            bindVer = Module.getKeyBindVersion();
            List<Module> boundList = cache.getFiltered(all, ModuleGridFilterCache.Scope.CATEGORY, Category.COMBAT, true, favs, favVer, bindVer);
            TestSupport.assertEquals(1, boundList.size(), "only Beta is bound in COMBAT");
            TestSupport.assertEquals("Beta", boundList.get(0).getName(), "bound COMBAT module is Beta");
            TestSupport.assertEquals(2, cache.getRecomputeCount(), "recompute on scope/boundOnly change");

            mZeta.setKeyBind(68);
            bindVer = Module.getKeyBindVersion();
            List<Module> boundList2 = cache.getFiltered(all, ModuleGridFilterCache.Scope.CATEGORY, Category.COMBAT, true, favs, favVer, bindVer);
            TestSupport.assertEquals(2, boundList2.size(), "Beta and Zeta now bound in COMBAT");
            TestSupport.assertEquals(3, cache.getRecomputeCount(), "recompute on bindVersion change when boundOnly=true");

            // 6. FAVORITES scope invalidates on favoritesVersion bump
            List<Module> favList = cache.getFiltered(all, ModuleGridFilterCache.Scope.FAVORITES, Category.COMBAT, false, favs, favVer, bindVer);
            TestSupport.assertEquals(1, favList.size(), "only Zeta in favorites");
            favs.add("Alpha");
            favVer++;
            List<Module> favList2 = cache.getFiltered(all, ModuleGridFilterCache.Scope.FAVORITES, Category.COMBAT, false, favs, favVer, bindVer);
            TestSupport.assertEquals(2, favList2.size(), "Alpha and Zeta in favorites");
            TestSupport.assertEquals("Alpha", favList2.get(0).getName(), "favorites sorted alphabetically");
        });
    }
}
