/*
 Copyright 2008-2010 Gephi
 Authors : Mathieu Bastian <mathieu.bastian@gephi.org>
 Website : http://www.gephi.org

 This file is part of Gephi.

 DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS HEADER.

 Copyright 2011 Gephi Consortium. All rights reserved.

 The contents of this file are subject to the terms of either the GNU
 General Public License Version 3 only ("GPL") or the Common
 Development and Distribution License("CDDL") (collectively, the
 "License"). You may not use this file except in compliance with the
 License. You can obtain a copy of the License at
 http://gephi.org/about/legal/license-notice/
 or /cddl-1.0.txt and /gpl-3.0.txt. See the License for the
 specific language governing permissions and limitations under the
 License.  When distributing the software, include this License Header
 Notice in each file and include the License files at
 /cddl-1.0.txt and /gpl-3.0.txt. If applicable, add the following below the
 License Header, with the fields enclosed by brackets [] replaced by
 your own identifying information:
 "Portions Copyrighted [year] [name of copyright owner]"

 If you wish your version of this file to be governed by only the CDDL
 or only the GPL Version 3, indicate your decision by adding
 "[Contributor] elects to include this software in this distribution
 under the [CDDL or GPL Version 3] license." If you do not indicate a
 single choice of license, a recipient has the option to distribute
 your version of this file under either the CDDL, the GPL Version 3 or
 to extend the choice of license to its licensees as provided above.
 However, if you add GPL Version 3 code and therefore, elected the GPL
 Version 3 license, then the option applies only if the new code is
 made subject to such option by the copyright holder.

 Contributor(s):

 Portions Copyrighted 2026 Gephi Consortium.
 */

package org.gephi.branding.desktop;

import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gephi.graph.api.Column;
import org.gephi.graph.api.Graph;
import org.gephi.graph.api.GraphController;
import org.gephi.graph.api.GraphModel;
import org.gephi.graph.api.Node;
import org.gephi.io.exporter.api.ExportController;
import org.gephi.io.importer.api.Container;
import org.gephi.io.importer.api.ImportController;
import org.gephi.io.processor.plugin.DefaultProcessor;
import org.gephi.layout.api.LayoutController;
import org.gephi.layout.spi.Layout;
import org.gephi.layout.spi.LayoutBuilder;
import org.gephi.project.api.Project;
import org.gephi.project.api.ProjectController;
import org.gephi.project.api.Workspace;
import org.gephi.statistics.api.StatisticsController;
import org.gephi.statistics.spi.Statistics;
import org.gephi.statistics.spi.StatisticsBuilder;
import org.netbeans.api.sendopts.CommandException;
import org.netbeans.spi.sendopts.Env;
import org.netbeans.spi.sendopts.Option;
import org.netbeans.spi.sendopts.OptionProcessor;
import org.openide.util.Lookup;
import org.openide.util.lookup.ServiceProvider;

/**
 * Spike: <code>gephi --cli &lt;command&gt; [args]</code> runs a command in the already running Gephi. The NetBeans
 * launcher forwards the arguments to this instance and tunnels stdin, stdout, stderr and the exit code back to the
 * calling terminal.
 */
@ServiceProvider(service = OptionProcessor.class)
public class CliCommandProcessor extends OptionProcessor {

    private final Option cliOption = Option.additionalArguments(Option.NO_SHORT_NAME, "cli");

    @Override
    protected Set<Option> getOptions() {
        return Collections.singleton(cliOption);
    }

    @Override
    protected void process(Env env, Map<Option, String[]> values) throws CommandException {
        List<String> args = new ArrayList<>(Arrays.asList(values.get(cliOption)));
        PrintStream out = new PrintStream(env.getOutputStream(), true, StandardCharsets.UTF_8);
        if (args.isEmpty()) {
            args.add("help");
        }
        String cmd = args.remove(0);
        try {
            switch (cmd) {
                case "help" -> out.println("commands: info | list layouts|statistics | import <file> | "
                    + "import-stdin <ext> | stat <name> | layout <iterations> <name> | top <column> [n] | "
                    + "export <file> | save <file.gephi>");
                case "info" -> info(out);
                case "list" -> list(out, args);
                case "import" -> importFile(out, resolve(env, args.get(0)));
                case "import-stdin" -> importStdin(out, env.getInputStream(), args.get(0));
                case "stat" -> stat(out, String.join(" ", args));
                case "layout" -> layout(out, Integer.parseInt(args.get(0)),
                    String.join(" ", args.subList(1, args.size())));
                case "top" -> top(out, args.get(0), args.size() > 1 ? Integer.parseInt(args.get(1)) : 10);
                case "export" -> export(out, resolve(env, args.get(0)));
                case "save" -> save(out, resolve(env, args.get(0)));
                default -> throw new CommandException(2, "Unknown command: " + cmd + " (try: gephi --cli help)");
            }
        } catch (CommandException e) {
            throw e;
        } catch (Exception e) {
            throw new CommandException(1, cmd + " failed: " + e);
        }
    }

    private static File resolve(Env env, String path) {
        File f = new File(path);
        return f.isAbsolute() ? f : new File(env.getCurrentDirectory(), path);
    }

    private static GraphModel graphModel() throws CommandException {
        Workspace ws = Lookup.getDefault().lookup(ProjectController.class).getCurrentWorkspace();
        if (ws == null) {
            throw new CommandException(3, "No workspace open in Gephi");
        }
        return Lookup.getDefault().lookup(GraphController.class).getGraphModel(ws);
    }

    private static void info(PrintStream out) throws CommandException {
        ProjectController pc = Lookup.getDefault().lookup(ProjectController.class);
        Project p = pc.getCurrentProject();
        out.println("project\t" + (p == null ? "-" : p.getName()));
        if (p == null) {
            return;
        }
        out.println("workspace\t" + pc.getCurrentWorkspace().getName());
        Graph g = graphModel().getGraphVisible();
        out.println("nodes\t" + g.getNodeCount());
        out.println("edges\t" + g.getEdgeCount());
        out.println("directed\t" + graphModel().isDirected());
    }

    private static void list(PrintStream out, List<String> args) {
        String what = args.isEmpty() ? "layouts" : args.get(0);
        if (what.startsWith("layout")) {
            Lookup.getDefault().lookupAll(LayoutBuilder.class).forEach(b -> out.println(b.getName()));
        } else {
            Lookup.getDefault().lookupAll(StatisticsBuilder.class).forEach(b -> out.println(b.getName()));
        }
    }

    private static void importFile(PrintStream out, File file) throws Exception {
        ImportController ic = Lookup.getDefault().lookup(ImportController.class);
        Container container = ic.importFile(file);
        if (container == null) {
            throw new CommandException(4, "No importer for " + file);
        }
        ProjectController pc = Lookup.getDefault().lookup(ProjectController.class);
        if (pc.getCurrentProject() == null) {
            pc.newProject();
        }
        Workspace ws = pc.newWorkspace(pc.getCurrentProject());
        ic.process(container, new DefaultProcessor(), ws);
        pc.openWorkspace(ws);
        Graph g = Lookup.getDefault().lookup(GraphController.class).getGraphModel(ws).getGraph();
        out.println("imported " + file.getName() + " into " + ws.getName() + ": " + g.getNodeCount()
            + " nodes, " + g.getEdgeCount() + " edges");
    }

    private static void importStdin(PrintStream out, InputStream in, String extension) throws Exception {
        File tmp = File.createTempFile("gephi-stdin", "." + extension);
        try {
            Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            importFile(out, tmp);
        } finally {
            tmp.delete();
        }
    }

    private static void stat(PrintStream out, String name) throws Exception {
        for (StatisticsBuilder b : Lookup.getDefault().lookupAll(StatisticsBuilder.class)) {
            if (b.getName().equalsIgnoreCase(name)) {
                graphModel();
                Statistics st = b.getStatistics();
                long t = System.currentTimeMillis();
                Lookup.getDefault().lookup(StatisticsController.class).execute(st);
                out.println("ran " + b.getName() + " in " + (System.currentTimeMillis() - t) + " ms");
                return;
            }
        }
        throw new CommandException(4, "No statistic named " + name);
    }

    private static void layout(PrintStream out, int iterations, String name) throws Exception {
        for (LayoutBuilder b : Lookup.getDefault().lookupAll(LayoutBuilder.class)) {
            if (b.getName().equalsIgnoreCase(name)) {
                graphModel();
                LayoutController lc = Lookup.getDefault().lookup(LayoutController.class);
                Layout layout = b.buildLayout();
                layout.resetPropertiesValues();
                lc.setLayout(layout);
                long t = System.currentTimeMillis();
                lc.executeLayout(iterations);
                Thread.sleep(50);
                while (lc.getModel().isRunning()) {
                    Thread.sleep(20);
                }
                out.println("ran " + b.getName() + " x" + iterations + " in " + (System.currentTimeMillis() - t)
                    + " ms");
                return;
            }
        }
        throw new CommandException(4, "No layout named " + name);
    }

    private static void top(PrintStream out, String columnId, int n) throws CommandException {
        GraphModel gm = graphModel();
        Column col = gm.getNodeTable().getColumn(columnId);
        if (col == null || !col.isNumber()) {
            throw new CommandException(4, "No numeric node column " + columnId + " (run a statistic first?)");
        }
        List<Node> nodes = new ArrayList<>(gm.getGraphVisible().getNodes().toCollection());
        nodes.sort((a, b) -> Double.compare(((Number) b.getAttribute(col)).doubleValue(),
            ((Number) a.getAttribute(col)).doubleValue()));
        for (Node node : nodes.subList(0, Math.min(n, nodes.size()))) {
            out.println(node.getLabel() + "\t" + node.getAttribute(col));
        }
    }

    private static void export(PrintStream out, File file) throws Exception {
        Lookup.getDefault().lookup(ExportController.class).exportFile(file);
        out.println("wrote " + file + " (" + file.length() + " bytes)");
    }

    private static void save(PrintStream out, File file) throws CommandException {
        ProjectController pc = Lookup.getDefault().lookup(ProjectController.class);
        if (pc.getCurrentProject() == null) {
            throw new CommandException(3, "No project open in Gephi");
        }
        pc.saveProject(pc.getCurrentProject(), file);
        out.println("saved " + file);
    }
}
