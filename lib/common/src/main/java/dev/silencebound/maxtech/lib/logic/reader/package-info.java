/**
 * Pack readers (M7L2): data files that map another mod's blocks to named sensor values read from the block entity's
 * saved data ({@code data/<namespace>/maxtech_storage/readers/**.json} or {@code maxtech_lib/readers}), so pack makers
 * add values without code. The file format ({@link dev.silencebound.maxtech.lib.logic.reader.PackReader}), the path
 * into saved data ({@link dev.silencebound.maxtech.lib.logic.reader.ReaderPath}), and the loaded set; Storage's sensors
 * load and read them.
 */
@NullMarked
package dev.silencebound.maxtech.lib.logic.reader;

import org.jspecify.annotations.NullMarked;
