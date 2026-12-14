package me.kitakeyos.j2me.infrastructure.hook;

import me.kitakeyos.j2me.domain.hook.model.MethodInterceptor;
import me.kitakeyos.j2me.domain.hook.model.MethodSignature;
import me.kitakeyos.j2me.domain.hook.repository.HookLookup;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class InMemoryHookRegistryTest {

    private final InMemoryHookRegistry registry = InMemoryHookRegistry.getInstance();
    private final MethodSignature paint = MethodSignature.of("a", "paint", "(I)V");
    private final MethodInterceptor passThrough = invocation -> invocation.proceed();

    @After
    public void clear() {
        registry.clear(7);
        registry.clear(8);
    }

    @Test
    public void midletClassesAreRewrittenWhenAnyInstanceHooksThem() {
        assertFalse(registry.isHooked(HookLookup.ALL_INSTANCES, paint));
        registry.register(7, paint, passThrough);

        assertTrue(registry.hasAnyHooks(HookLookup.ALL_INSTANCES));
        assertTrue(registry.hasHooksForClass(HookLookup.ALL_INSTANCES, "a"));
        assertTrue(registry.isHooked(HookLookup.ALL_INSTANCES, paint));
    }

    @Test
    public void hooksOfOneInstanceDoNotRunInAnother() {
        registry.register(7, paint, passThrough);

        assertNotNull(registry.find(7, paint));
        assertNull("another game's class 'a' is not hooked", registry.find(8, paint));
        assertNull("unresolved instance finds only ALL-scope hooks", registry.find(HookLookup.ALL_INSTANCES, paint));
    }
}
