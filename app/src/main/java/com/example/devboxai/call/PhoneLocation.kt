package com.example.devboxai.call

/**
 * Number se approximate location (circle/state) nikalta hai.
 *
 * NOTE (Boss ko bataya gaya): Kisi dusre bande ki LIVE GPS location call se
 * nahi mil sakti — koi app ye nahi kar sakta. Ye sirf number ke original
 * circle/state ka andaza hai (number port ho gaya ho to purana circle
 * dikhega). Landline par STD code se sheher pakka milta hai.
 */
object PhoneLocation {

    /** Returns a human-readable location like "Bihar", "Patna, Bihar" or "India". */
    fun locationFor(rawNumber: String?): String {
        if (rawNumber.isNullOrBlank()) return "Unknown number"
        var digits = rawNumber.filter { it.isDigit() }
        if (digits.isEmpty()) return "Unknown number"

        // International format: 91XXXXXXXXXX (12 digit) -> drop country code
        if (digits.length == 12 && digits.startsWith("91")) digits = digits.drop(2)
        // 0 + 10 digit mobile
        if (digits.length == 11 && digits.startsWith("0") && digits[1] in '6'..'9') {
            digits = digits.drop(1)
        }

        // Landline: 0 + STD code + number
        if (digits.startsWith("0") && digits.length >= 10) {
            val std = digits.drop(1) // STD code without leading 0
            for (len in 4 downTo 2) {
                if (std.length >= len) {
                    STD_CODES[std.substring(0, len)]?.let { return it }
                }
            }
            return "India (landline)"
        }

        // Mobile: 10 digit, 6-9 se shuru
        if (digits.length == 10 && digits[0] in '6'..'9') {
            MOBILE_CIRCLES[digits.substring(0, 4)]?.let { return it }
            return "India"
        }

        // Bahar ka number
        if (rawNumber.trim().startsWith("+") && !rawNumber.trim().startsWith("+91")) {
            return "India ke bahar se"
        }
        return "India"
    }

    // STD code (bina 0 ke) -> Sheher, State
    private val STD_CODES = mapOf(
        "11" to "Delhi",
        "22" to "Mumbai, Maharashtra",
        "33" to "Kolkata, West Bengal",
        "44" to "Chennai, Tamil Nadu",
        "80" to "Bengaluru, Karnataka",
        "40" to "Hyderabad, Telangana",
        "20" to "Pune, Maharashtra",
        "79" to "Ahmedabad, Gujarat",
        "141" to "Jaipur, Rajasthan",
        "522" to "Lucknow, Uttar Pradesh",
        "512" to "Kanpur, Uttar Pradesh",
        "612" to "Patna, Bihar",
        "651" to "Ranchi, Jharkhand",
        "674" to "Bhubaneswar, Odisha",
        "361" to "Guwahati, Assam",
        "172" to "Chandigarh",
        "731" to "Indore, Madhya Pradesh",
        "755" to "Bhopal, Madhya Pradesh",
        "261" to "Surat, Gujarat",
        "265" to "Vadodara, Gujarat",
        "484" to "Kochi, Kerala",
        "422" to "Coimbatore, Tamil Nadu",
        "452" to "Madurai, Tamil Nadu",
        "532" to "Prayagraj, Uttar Pradesh",
        "542" to "Varanasi, Uttar Pradesh",
        "562" to "Agra, Uttar Pradesh",
        "120" to "Noida, Uttar Pradesh",
        "124" to "Gurugram, Haryana",
        "129" to "Faridabad, Haryana",
        "161" to "Ludhiana, Punjab",
        "183" to "Amritsar, Punjab",
        "191" to "Jammu",
        "194" to "Srinagar",
        "177" to "Shimla, Himachal Pradesh",
        "135" to "Dehradun, Uttarakhand",
        "771" to "Raipur, Chhattisgarh",
        "751" to "Gwalior, Madhya Pradesh",
        "891" to "Visakhapatnam, Andhra Pradesh",
        "866" to "Vijayawada, Andhra Pradesh",
        "832" to "Panaji, Goa",
        "824" to "Mangaluru, Karnataka",
        "821" to "Mysuru, Karnataka",
        "495" to "Kozhikode, Kerala",
        "471" to "Thiruvananthapuram, Kerala",
        "487" to "Thrissur, Kerala",
        "431" to "Tiruchirappalli, Tamil Nadu",
        "657" to "Jamshedpur, Jharkhand",
        "641" to "Bhagalpur, Bihar",
        "621" to "Muzaffarpur, Bihar",
        "625" to "Darbhanga, Bihar",
        "645" to "Gaya, Bihar",
        "654" to "Dhanbad, Jharkhand",
        "655" to "Bokaro, Jharkhand",
        "658" to "Hazaribagh, Jharkhand",
        "659" to "Giridih, Jharkhand",
        "653" to "Deoghar, Jharkhand"
    )

    // Mobile number ke pehle 4 digit -> Circle/State (har prefix ek hi baar)
    private val MOBILE_CIRCLES = mapOf(
        // Bihar
        "6200" to "Bihar", "6201" to "Bihar", "6202" to "Bihar", "6203" to "Bihar",
        "6204" to "Bihar", "6205" to "Bihar", "6206" to "Bihar", "6207" to "Bihar",
        "6208" to "Bihar", "6209" to "Bihar", "6299" to "Bihar", "7070" to "Bihar",
        "7250" to "Bihar", "7320" to "Bihar", "7488" to "Bihar", "7542" to "Bihar",
        "7631" to "Bihar", "7762" to "Bihar", "7857" to "Bihar", "7979" to "Bihar",
        "8210" to "Bihar", "8228" to "Bihar", "8292" to "Bihar", "8340" to "Bihar",
        "8409" to "Bihar", "8507" to "Bihar", "8544" to "Bihar", "8789" to "Bihar",
        "8809" to "Bihar", "8986" to "Bihar", "9006" to "Bihar", "9060" to "Bihar",
        "9097" to "Bihar", "9123" to "Bihar", "9155" to "Bihar", "9199" to "Bihar",
        "9262" to "Bihar", "9304" to "Bihar", "9334" to "Bihar", "9430" to "Bihar",
        "9431" to "Bihar", "9470" to "Bihar", "9471" to "Bihar", "9472" to "Bihar",
        "9473" to "Bihar", "9608" to "Bihar", "9708" to "Bihar", "9709" to "Bihar",
        "9771" to "Bihar", "9801" to "Bihar", "9835" to "Bihar", "9931" to "Bihar",
        "9934" to "Bihar", "9939" to "Bihar", "9955" to "Bihar",
        // Jharkhand
        "7004" to "Jharkhand", "7294" to "Jharkhand", "7367" to "Jharkhand",
        "7992" to "Jharkhand", "8298" to "Jharkhand", "8709" to "Jharkhand",
        "9065" to "Jharkhand", "9128" to "Jharkhand", "9308" to "Jharkhand",
        // Delhi
        "9810" to "Delhi", "9811" to "Delhi", "9818" to "Delhi", "9899" to "Delhi",
        "9910" to "Delhi", "9911" to "Delhi", "9953" to "Delhi", "9999" to "Delhi",
        "9711" to "Delhi", "9717" to "Delhi", "9650" to "Delhi", "9560" to "Delhi",
        "9540" to "Delhi", "9013" to "Delhi", "8800" to "Delhi", "8447" to "Delhi",
        "8287" to "Delhi", "7838" to "Delhi", "7042" to "Delhi", "9958" to "Delhi",
        "9716" to "Delhi", "9891" to "Delhi", "9654" to "Delhi", "9990" to "Delhi",
        "9643" to "Delhi", "9644" to "Delhi", "9718" to "Delhi",
        // Mumbai
        "9820" to "Mumbai, Maharashtra", "9821" to "Mumbai, Maharashtra",
        "9867" to "Mumbai, Maharashtra", "9869" to "Mumbai, Maharashtra",
        "9892" to "Mumbai, Maharashtra", "9920" to "Mumbai, Maharashtra",
        "9930" to "Mumbai, Maharashtra", "9967" to "Mumbai, Maharashtra",
        "9987" to "Mumbai, Maharashtra", "9702" to "Mumbai, Maharashtra",
        "9819" to "Mumbai, Maharashtra", "9167" to "Mumbai, Maharashtra",
        "9320" to "Mumbai, Maharashtra", "9321" to "Mumbai, Maharashtra",
        "9322" to "Mumbai, Maharashtra", "9323" to "Mumbai, Maharashtra",
        "9324" to "Mumbai, Maharashtra", "9325" to "Mumbai, Maharashtra",
        // Maharashtra (Mumbai ke bahar)
        "9822" to "Maharashtra", "9823" to "Maharashtra", "9890" to "Maharashtra",
        "9921" to "Maharashtra", "9922" to "Maharashtra", "9923" to "Maharashtra",
        "9420" to "Maharashtra", "9421" to "Maharashtra", "9422" to "Maharashtra",
        "9423" to "Maharashtra", "9403" to "Maharashtra", "9404" to "Maharashtra",
        "9405" to "Maharashtra", "9970" to "Maharashtra", "9975" to "Maharashtra",
        "9011" to "Maharashtra", "9860" to "Maharashtra", "8805" to "Maharashtra",
        "8087" to "Maharashtra", "7030" to "Maharashtra",
        // Kolkata
        "9830" to "Kolkata, West Bengal", "9831" to "Kolkata, West Bengal",
        "9836" to "Kolkata, West Bengal", "9874" to "Kolkata, West Bengal",
        "9883" to "Kolkata, West Bengal", "9903" to "Kolkata, West Bengal",
        "9432" to "Kolkata, West Bengal", "9433" to "Kolkata, West Bengal",
        "9007" to "Kolkata, West Bengal", "9038" to "Kolkata, West Bengal",
        "9163" to "Kolkata, West Bengal",
        // West Bengal (Kolkata ke bahar)
        "9474" to "West Bengal", "9475" to "West Bengal", "9476" to "West Bengal",
        "9477" to "West Bengal", "9478" to "West Bengal", "9479" to "West Bengal",
        "9732" to "West Bengal", "9733" to "West Bengal", "9734" to "West Bengal",
        "9735" to "West Bengal", "9736" to "West Bengal", "9737" to "West Bengal",
        "9832" to "West Bengal", "9834" to "West Bengal", "9932" to "West Bengal",
        "9933" to "West Bengal", "9679" to "West Bengal", "9547" to "West Bengal",
        "8768" to "West Bengal", "8016" to "West Bengal",
        // Uttar Pradesh (East)
        "9415" to "Uttar Pradesh", "9450" to "Uttar Pradesh", "9451" to "Uttar Pradesh",
        "9452" to "Uttar Pradesh", "9453" to "Uttar Pradesh", "9454" to "Uttar Pradesh",
        "9455" to "Uttar Pradesh", "9456" to "Uttar Pradesh", "9457" to "Uttar Pradesh",
        "9458" to "Uttar Pradesh", "9459" to "Uttar Pradesh", "9792" to "Uttar Pradesh",
        "9793" to "Uttar Pradesh", "9794" to "Uttar Pradesh", "9795" to "Uttar Pradesh",
        "9796" to "Uttar Pradesh", "9797" to "Uttar Pradesh", "9798" to "Uttar Pradesh",
        "9799" to "Uttar Pradesh", "9005" to "Uttar Pradesh", "9044" to "Uttar Pradesh",
        "9045" to "Uttar Pradesh", "9046" to "Uttar Pradesh", "9047" to "Uttar Pradesh",
        "9048" to "Uttar Pradesh", "9049" to "Uttar Pradesh", "9151" to "Uttar Pradesh",
        "9152" to "Uttar Pradesh", "9153" to "Uttar Pradesh", "9154" to "Uttar Pradesh",
        "9156" to "Uttar Pradesh", "9157" to "Uttar Pradesh", "9158" to "Uttar Pradesh",
        "9159" to "Uttar Pradesh",
        // Uttar Pradesh (West)
        "9410" to "Uttar Pradesh", "9411" to "Uttar Pradesh", "9412" to "Uttar Pradesh",
        "9413" to "Uttar Pradesh", "9414" to "Uttar Pradesh", "9416" to "Uttar Pradesh",
        "9417" to "Uttar Pradesh", "9837" to "Uttar Pradesh", "9838" to "Uttar Pradesh",
        "9839" to "Uttar Pradesh", "9719" to "Uttar Pradesh", "9715" to "Uttar Pradesh",
        "9714" to "Uttar Pradesh", "9713" to "Uttar Pradesh", "9712" to "Uttar Pradesh",
        "9710" to "Uttar Pradesh",
        // Himachal Pradesh / Jammu & Kashmir
        "9418" to "Himachal Pradesh", "9816" to "Himachal Pradesh",
        "9817" to "Himachal Pradesh", "9419" to "Jammu & Kashmir",
        // Madhya Pradesh
        "9826" to "Madhya Pradesh", "9827" to "Madhya Pradesh",
        "9893" to "Madhya Pradesh", "9926" to "Madhya Pradesh",
        "9300" to "Madhya Pradesh", "9301" to "Madhya Pradesh",
        "9302" to "Madhya Pradesh", "9303" to "Madhya Pradesh",
        "9305" to "Madhya Pradesh", "9306" to "Madhya Pradesh",
        "9307" to "Madhya Pradesh", "9309" to "Madhya Pradesh",
        "9424" to "Madhya Pradesh", "9425" to "Madhya Pradesh",
        "9426" to "Madhya Pradesh", "9427" to "Madhya Pradesh",
        "9428" to "Madhya Pradesh", "9429" to "Madhya Pradesh",
        // Rajasthan
        "9828" to "Rajasthan", "9829" to "Rajasthan", "9928" to "Rajasthan",
        "9929" to "Rajasthan", "9780" to "Rajasthan", "9781" to "Rajasthan",
        "9782" to "Rajasthan", "9783" to "Rajasthan", "9784" to "Rajasthan",
        "9785" to "Rajasthan", "9786" to "Rajasthan", "9787" to "Rajasthan",
        "9788" to "Rajasthan", "9789" to "Rajasthan", "9602" to "Rajasthan",
        "9630" to "Rajasthan", "9631" to "Rajasthan", "9632" to "Rajasthan",
        "9633" to "Rajasthan", "9634" to "Rajasthan", "9635" to "Rajasthan",
        "9636" to "Rajasthan", "9637" to "Rajasthan", "9638" to "Rajasthan",
        "9639" to "Rajasthan",
        // Gujarat
        "9824" to "Gujarat", "9825" to "Gujarat", "9898" to "Gujarat",
        "9924" to "Gujarat", "9925" to "Gujarat", "9974" to "Gujarat",
        "9979" to "Gujarat", "9879" to "Gujarat", "9720" to "Gujarat",
        "9721" to "Gujarat", "9722" to "Gujarat", "9723" to "Gujarat",
        "9724" to "Gujarat", "9725" to "Gujarat", "9726" to "Gujarat",
        "9727" to "Gujarat", "9728" to "Gujarat", "9729" to "Gujarat",
        // Punjab
        "9814" to "Punjab", "9815" to "Punjab", "9872" to "Punjab",
        "9876" to "Punjab", "9888" to "Punjab", "9914" to "Punjab",
        "9915" to "Punjab", "9460" to "Punjab", "9461" to "Punjab",
        "9462" to "Punjab", "9463" to "Punjab", "9464" to "Punjab",
        "9465" to "Punjab", "9466" to "Punjab", "9467" to "Punjab",
        "9468" to "Punjab", "9469" to "Punjab",
        // Haryana
        "9812" to "Haryana", "9813" to "Haryana", "9896" to "Haryana",
        "9897" to "Haryana", "9991" to "Haryana", "9992" to "Haryana",
        // Kerala
        "9846" to "Kerala", "9847" to "Kerala", "9895" to "Kerala",
        "9946" to "Kerala", "9947" to "Kerala", "9446" to "Kerala",
        "9447" to "Kerala", "9490" to "Kerala", "9491" to "Kerala",
        "9492" to "Kerala", "9493" to "Kerala", "9494" to "Kerala",
        "9495" to "Kerala", "9496" to "Kerala", "9497" to "Kerala",
        "9498" to "Kerala", "9499" to "Kerala",
        // Tamil Nadu
        "9840" to "Tamil Nadu", "9841" to "Tamil Nadu", "9842" to "Tamil Nadu",
        "9843" to "Tamil Nadu", "9844" to "Tamil Nadu", "9845" to "Tamil Nadu",
        "9848" to "Tamil Nadu", "9849" to "Tamil Nadu", "9894" to "Tamil Nadu",
        "9940" to "Tamil Nadu", "9941" to "Tamil Nadu", "9942" to "Tamil Nadu",
        "9943" to "Tamil Nadu", "9944" to "Tamil Nadu", "9945" to "Tamil Nadu",
        "9948" to "Tamil Nadu", "9949" to "Tamil Nadu",
        // Karnataka
        "9886" to "Karnataka", "9887" to "Karnataka", "9900" to "Karnataka",
        "9901" to "Karnataka", "9902" to "Karnataka", "9740" to "Karnataka",
        "9741" to "Karnataka", "9742" to "Karnataka", "9743" to "Karnataka",
        "9610" to "Karnataka", "9611" to "Karnataka", "9612" to "Karnataka",
        "9613" to "Karnataka", "9614" to "Karnataka", "9615" to "Karnataka",
        "9616" to "Karnataka", "9617" to "Karnataka", "9618" to "Karnataka",
        "9619" to "Karnataka",
        // Andhra Pradesh / Telangana
        "9703" to "Andhra Pradesh / Telangana", "9704" to "Andhra Pradesh / Telangana",
        "9705" to "Andhra Pradesh / Telangana", "9706" to "Andhra Pradesh / Telangana",
        "9707" to "Andhra Pradesh / Telangana", "9866" to "Andhra Pradesh / Telangana",
        "9959" to "Andhra Pradesh / Telangana", "9960" to "Andhra Pradesh / Telangana",
        "9961" to "Andhra Pradesh / Telangana", "9962" to "Andhra Pradesh / Telangana",
        "9963" to "Andhra Pradesh / Telangana", "9964" to "Andhra Pradesh / Telangana",
        "9965" to "Andhra Pradesh / Telangana", "9966" to "Andhra Pradesh / Telangana",
        // Odisha
        "9435" to "Odisha", "9436" to "Odisha", "9437" to "Odisha",
        "9438" to "Odisha", "9439" to "Odisha", "9770" to "Odisha",
        "9776" to "Odisha", "9777" to "Odisha", "9778" to "Odisha",
        "9779" to "Odisha", "9937" to "Odisha", "9938" to "Odisha",
        "9850" to "Odisha", "9851" to "Odisha", "9852" to "Odisha",
        "9853" to "Odisha", "9854" to "Odisha", "9855" to "Odisha",
        "9856" to "Odisha", "9857" to "Odisha", "9858" to "Odisha",
        "9859" to "Odisha",
        // Assam / North East
        "9954" to "Assam", "9957" to "Assam", "9864" to "Assam",
        "9865" to "Assam"
    )
}
