module ai.timefold.solver.examples.banquet {
    exports ai.timefold.solver.examples.banquet.app;
    exports ai.timefold.solver.examples.banquet.data;
    exports ai.timefold.solver.examples.banquet.domain;
    exports ai.timefold.solver.examples.banquet.settings;
    exports ai.timefold.solver.examples.banquet.solver;

    opens ai.timefold.solver.examples.banquet.domain to ai.timefold.solver.core;

    requires ai.timefold.solver.core;
}
