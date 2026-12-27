package com.linguamate.course;

import java.nio.file.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnNotWebApplication
record ImportCommand(LessonImporter importer) implements ApplicationRunner {
    public void run(ApplicationArguments args) throws Exception {
        if(args.containsOption("catalog.history")) {
            var key=args.getOptionValues("catalog.history").getFirst().split(":");
            System.out.println(importer.history(key[0],Integer.parseInt(key[1])));
        } else {
            var source=Files.readString(Path.of(args.getOptionValues("catalog.file").getFirst()));
            var publish=java.util.List.of("true").equals(args.getOptionValues("catalog.publish"));
            importer.run(source,publish).forEach(System.out::println);
        }
    }
}
