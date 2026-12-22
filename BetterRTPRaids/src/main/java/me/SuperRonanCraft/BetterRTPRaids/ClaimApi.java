package me.SuperRonanCraft.BetterRTPRaids;

import org.bukkit.plugin.Plugin;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Public, read-only optional API access. Keep the many optional APIs out of the
 * addon classpath and resolve against the actual installed plugin (not Core's loader).
 * Cache exact method signatures for the duration of one discovery.
 */
final class ClaimApi {
    private final ClassLoader loader;
    private final Map<List<Object>, Method> methods = new HashMap<>();
    private final Map<List<Object>, Field> fields = new HashMap<>();

    ClaimApi(Plugin plugin) { loader = plugin.getClass().getClassLoader(); }

    Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    Object staticCall(String owner, String method) throws ReflectiveOperationException {
        return call(type(owner), null, method, new Class<?>[0]);
    }

    Object staticCall(String owner, String method, Class<?> argType, Object arg) throws ReflectiveOperationException {
        return call(type(owner), null, method, new Class<?>[]{argType}, arg);
    }

    Object get(Object target, String method) throws ReflectiveOperationException {
        return call(target.getClass(), target, method, new Class<?>[0]);
    }

    Object get(Object target, String method, Class<?> argType, Object arg) throws ReflectiveOperationException {
        return call(target.getClass(), target, method, new Class<?>[]{argType}, arg);
    }

    Object get(Object target, String method, Class<?>[] argTypes, Object... args) throws ReflectiveOperationException {
        return call(target.getClass(), target, method, argTypes, args);
    }

    Object field(Object target, String name) throws ReflectiveOperationException {
        return field(target.getClass(), target, name);
    }

    private Object field(Class<?> owner, Object target, String name) throws ReflectiveOperationException {
        List<Object> key = Arrays.asList(owner, name);
        Field field = fields.get(key);
        if (field == null) {
            field = owner.getField(name);
            fields.put(key, field);
        }
        return field.get(target);
    }

    private Object call(Class<?> owner, Object target, String name, Class<?>[] args, Object... values)
            throws ReflectiveOperationException {
        List<Object> key = Arrays.asList(owner, name, Arrays.asList(args));
        Method method = methods.get(key);
        if (method == null) {
            method = publicMethod(owner, name, args);
            methods.put(key, method);
        }
        return method.invoke(target, values);
    }

    // A public API interface can be implemented by a non-public implementation.
    // Invoke its public declaration rather than breaking access restrictions.
    private static Method publicMethod(Class<?> owner, String name, Class<?>[] args) throws NoSuchMethodException {
        Method method = owner.getMethod(name, args);
        if (Modifier.isPublic(method.getDeclaringClass().getModifiers())) return method;
        for (Class<?> parent : owner.getInterfaces()) {
            try { return publicMethod(parent, name, args); }
            catch (NoSuchMethodException ignored) { }
        }
        Class<?> parent = owner.getSuperclass();
        if (parent != null) return publicMethod(parent, name, args);
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    boolean yes(Object target, String method) throws ReflectiveOperationException {
        return (Boolean) get(target, method);
    }

    boolean yes(Object target, String method, Class<?> argType, Object arg) throws ReflectiveOperationException {
        return (Boolean) get(target, method, argType, arg);
    }

    int integer(Object target, String method) throws ReflectiveOperationException {
        return ((Number) get(target, method)).intValue();
    }

    static Object unwrap(Object value) {
        return value instanceof Optional ? ((Optional<?>) value).orElse(null) : value;
    }

    static List<?> list(Object value) {
        if (value == null) return Collections.emptyList();
        if (value instanceof Map) value = ((Map<?, ?>) value).values();
        if (value instanceof Collection) return new ArrayList<>((Collection<?>) value);
        if (value.getClass().isArray()) {
            List<Object> result = new ArrayList<>();
            for (int i = 0; i < Array.getLength(value); i++) result.add(Array.get(value, i));
            return result;
        }
        throw new IllegalArgumentException("Unexpected claim collection type: " + value.getClass().getName());
    }

    static Map<?, ?> map(Object value) {
        if (value == null) return Collections.emptyMap();
        return (Map<?, ?>) value;
    }
}
