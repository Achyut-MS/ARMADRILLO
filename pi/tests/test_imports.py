import importlib
import pkgutil

import armadrillo


def test_every_module_imports():
    for module in pkgutil.walk_packages(armadrillo.__path__, "armadrillo."):
        if module.name.endswith(".__main__"):
            continue  # entry points run on import-time argument parsing only inside main()
        importlib.import_module(module.name)


def test_entry_points_import():
    for name in ("armadrillo.__main__", "armadrillo.camera.__main__"):
        importlib.import_module(name)
