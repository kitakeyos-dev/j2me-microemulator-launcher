package me.kitakeyos.j2me.domain.injection.model;

/**
 * Code a plugin runs inside a running game instance.
 * <p>
 * Implement it in a plugin JAR (and give the class a public no-argument
 * constructor); every implementation shows up under the game's plugin and in
 * the instance's "Run" menu. It runs on a thread of the instance, so it is
 * stopped with the instance and slowed or sped up with it.
 *
 * <pre>
 * public class ShowScore implements InjectionEntry {
 *     public void execute(InjectionContext ctx) throws Exception {
 *         Object canvas = ctx.get("GameCanvas", "instance");
 *         ctx.log().info("score = " + ctx.get(canvas, "score"));
 *     }
 * }
 * </pre>
 */
public interface InjectionEntry {

    void execute(InjectionContext ctx) throws Exception;
}
