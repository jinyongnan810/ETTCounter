//
//  Item.swift
//  ETTCounter
//
//  Created by Yuunan kin on 2026/11/30.
//

import Foundation
import SwiftData

@Model
final class Item {
    var timestamp: Date
    
    init(timestamp: Date) {
        self.timestamp = timestamp
    }
}
