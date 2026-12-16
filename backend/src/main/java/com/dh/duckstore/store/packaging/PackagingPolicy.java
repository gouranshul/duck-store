package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.warehouse.domain.Size;

import java.util.EnumMap;
import java.util.Map;

/** Duck size decides the package (brief 3b, rules 1-3). A lookup table, not a chain of ifs. */
public final class PackagingPolicy {

    private final Map<Size, PackageType> packageBySize = new EnumMap<>(Size.class);

    public PackagingPolicy() {
        packageBySize.put(Size.XLARGE, PackageType.WOOD);
        packageBySize.put(Size.LARGE, PackageType.WOOD);
        packageBySize.put(Size.MEDIUM, PackageType.CARDBOARD);
        packageBySize.put(Size.SMALL, PackageType.PLASTIC);
        packageBySize.put(Size.XSMALL, PackageType.PLASTIC);
        for (Size size : Size.values()) {
            if (!packageBySize.containsKey(size)) {
                throw new IllegalStateException("No package defined for size " + size);
            }
        }
    }

    public PackageType packageFor(Size size) {
        return packageBySize.get(size);
    }
}
