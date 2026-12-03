import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface MyBean {
}

class SecretKey {
	String value;

	SecretKey(String value) {
		this.value = value;
	}
}

class Encoder {
	SecretKey key;

	Encoder(SecretKey key) {
		this.key = key;
	}

	String sign(String user) {
		return user + "#" + key.value;
	}
}

class MySecurityConfig {
	@MyBean
	Encoder encoder(SecretKey key) {
		System.out.println("  apelez encoder(key)");
		return new Encoder(key);
	}

	@MyBean
	SecretKey secretKey() {
		System.out.println("  apelez secretKey()");
		return new SecretKey("abc123");
	}

	String helper() {
		System.out.println("  apelez helper()");
		return "fara @MyBean";
	}
}

class MiniSpring {
	private final Map<Class<?>, Object> beans = new HashMap<>();

	void start(Object config) throws Exception {
		List<Method> pending = new ArrayList<>();
		for (Method method : config.getClass().getDeclaredMethods()) {
			if (method.isAnnotationPresent(MyBean.class)) {
				pending.add(method);
			}
		}
		while (!pending.isEmpty()) {
			Method ready = null;
			Object[] args = null;
			for (Method method : pending) {
				Class<?>[] types = method.getParameterTypes();
				Object[] candidate = new Object[types.length];
				boolean allFound = true;
				for (int i = 0; i < types.length; i++) {
					candidate[i] = beans.get(types[i]);
					allFound = allFound && candidate[i] != null;
				}
				if (allFound) {
					ready = method;
					args = candidate;
					break;
				}
			}
			if (ready == null) {
				throw new IllegalStateException("Lipseste un bean pentru " + pending);
			}
			Object bean = ready.invoke(config, args);
			beans.put(ready.getReturnType(), bean);
			pending.remove(ready);
		}
	}

	<T> T get(Class<T> type) {
		return type.cast(beans.get(type));
	}
}

public class Demo {
	public static void main(String[] args) throws Exception {
		MiniSpring spring = new MiniSpring();
		System.out.println("Pornire:");
		spring.start(new MySecurityConfig());
		System.out.println("Folosire:");
		Encoder encoder = spring.get(Encoder.class);
		System.out.println("  " + encoder.sign("stefan"));
	}
}
