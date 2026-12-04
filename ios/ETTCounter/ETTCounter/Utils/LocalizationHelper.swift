import Foundation

/// Lightweight wrapper for resolving localized strings and formatted patterns.
nonisolated enum L10n {
    /// Looks up a localized string for the given localization key.
    static func string(_ key: String.LocalizationValue) -> String {
        String(localized: key)
    }

    /// Formats a localized format string using the current locale and arguments.
    static func format(_ key: String.LocalizationValue, _ args: CVarArg...) -> String {
        let pattern = String(localized: key)
        return String(format: pattern, locale: Locale.current, arguments: args)
    }
}
