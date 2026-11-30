import Foundation

nonisolated enum L10n {
    static func string(_ key: String.LocalizationValue) -> String {
        String(localized: key)
    }

    static func format(_ key: String.LocalizationValue, _ args: CVarArg...) -> String {
        let pattern = String(localized: key)
        return String(format: pattern, locale: Locale.current, arguments: args)
    }
}
